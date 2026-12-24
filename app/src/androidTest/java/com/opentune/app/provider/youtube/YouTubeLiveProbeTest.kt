package com.opentune.app.provider.youtube

import com.opentune.app.domain.model.AudioQuality as AppQuality
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.time.measureTimedValue

/**
 * Phase 3D.2 one-time LIVE probe (approved by the maintainer). Skipped unless run by hand with
 * `-e melofyLiveProbe true`. It never runs in normal test runs, because tests must not make live
 * requests.
 *
 * It saves raw YouTube Music search and suggestion responses (to be scrubbed into JVM fixtures),
 * and calls InnerTubeX's public extractor, without a TokenProvider and with SABR and HLS off, on
 * a few songs. Each stream is checked with two small byte-range requests. Stream URLs are never
 * logged or saved: only their host and whether they carry an expiry.
 */
@RunWith(AndroidJUnit4::class)
class YouTubeLiveProbeTest {

    private val arguments = InstrumentationRegistry.getArguments()
    private val outDir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "youtube-probe")

    @Test
    fun probeYouTubeSearchAndExtraction() = runBlocking {
        assumeTrue("Live probe runs only by hand", arguments.getString("melofyLiveProbe") == "true")
        outDir.deleteRecursively()
        outDir.mkdirs()
        // InnerTubeX sends @Serializable request bodies, so the caller's client must serialise JSON.
        val http = HttpClient(OkHttp) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true })
            }
        }
        val innerTube = InnerTube(httpClient = http)
        val store = RemotePlayerConfigStore(httpClient = http, repository = PlayerConfigRepository.disabled())
        val cipher = YouTubeCipherService(http, store)
        val extractor = InnerTubeExtractor(
            configParser = YtConfigParserImpl(http, innerTube, store, cipherService = cipher),
            cipherService = cipher,
            innerTube = innerTube,
        )
        try {
            save("suggestions_bohem.json", innerTube.getSearchSuggestions(YouTubeClient.WEB_REMIX, "bohem").bodyAsText())
            val ids = mutableListOf<String>()
            QUERIES.forEachIndexed { index, query ->
                val songs = innerTube.search(YouTubeClient.WEB_REMIX, query = query, params = SONGS_FILTER).bodyAsText()
                save("search_songs_$index.json", songs)
                firstVideoId(songs)?.let(ids::add)
                if (index == 0) {
                    val all = innerTube.search(YouTubeClient.WEB_REMIX, query = query).bodyAsText()
                    save("search_all_$index.json", all)
                    firstVideoId(all)?.let(ids::add)
                }
                delay(PAUSE_MS)
            }
            ids.distinct().forEach { id ->
                probeExtraction(extractor, id)
                delay(PAUSE_MS)
            }
        } finally {
            innerTube.close()
            http.close()
        }
    }

    /**
     * A session that refuses everything is replaced, and real songs play in the new one, made just as
     * the app makes it. Skipped unless run by hand with `-e melofyRenewProbe true`.
     */
    @Test
    fun aRefusedSessionIsReplacedByOneThatPlays(): Unit = runBlocking {
        assumeTrue("Live probe runs only by hand", arguments.getString("melofyRenewProbe") == "true")
        outDir.mkdirs()
        val http = createYouTubeHttpClient(OkHttp.create())
        val refusing = object : YouTubeStreamExtractor {
            override suspend fun extract(videoId: String, quality: AppQuality) =
                throw StreamResolveException(StreamResolveException.Reason.NO_PLAYABLE_STREAM, "refused for the test", null, null)
            override suspend fun prewarm() = Unit
        }
        var renewed = 0
        val extractor = RenewingStreamExtractor(refusing, onRenewed = { renewed++ }) {
            InnerTubeStreamExtractor(YouTubeModule.openExtractor(http, InnerTube(httpClient = http)))
        }
        try {
            for (id in listOf("dQw4w9WgXcQ", "fJ9rUzIMcZQ", "kJQP7kiw5Fk")) {
                val (stream, took) = measureTimedValue { extractor.extract(id, AppQuality.HIGH) }
                log("renewed=$renewed video=$id took=${took.inWholeMilliseconds}ms itag=${stream?.itag} unplayable=${stream.whyUnplayable()}")
                assertNull(stream.whyUnplayable())
                delay(PAUSE_MS)
            }
            assertEquals(1, renewed)
        } finally {
            http.close()
        }
    }

    /**
     * Saves YouTube Music's own browse pages, signed out, as Home and Explore read them: the home
     * feed, new releases, moods and genres, one mood's page, one album and one playlist. Skipped
     * unless run by hand with `-e melofyBrowseProbe true`. Nothing is played or extracted.
     */
    @Test
    fun probeYouTubeMusicBrowse(): Unit = runBlocking {
        assumeTrue("Live probe runs only by hand", arguments.getString("melofyBrowseProbe") == "true")
        outDir.deleteRecursively()
        outDir.mkdirs()
        val http = HttpClient(OkHttp) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true })
            }
        }
        val innerTube = InnerTube(httpClient = http)
        try {
            suspend fun page(name: String, browseId: String, params: String? = null): String {
                val body = innerTube.browse(YouTubeClient.WEB_REMIX, browseId = browseId, params = params).bodyAsText()
                save(name, body)
                delay(PAUSE_MS)
                return body
            }
            val home = page("browse_home.json", "FEmusic_home")
            val releases = page("browse_new_releases.json", "FEmusic_new_releases")
            val moods = page("browse_moods.json", "FEmusic_moods_and_genres")
            MOOD.find(moods)?.let { page("browse_mood.json", it.groupValues[1], it.groupValues[2]) }
            // Signed out, the home feed holds playlists only; new releases holds albums.
            (ALBUM.find(home) ?: ALBUM.find(releases))?.let { page("browse_album.json", it.groupValues[1]) }
            PLAYLIST.find(home)?.let { page("browse_playlist.json", it.groupValues[1]) }
            Unit
        } finally {
            innerTube.close()
            http.close()
        }
    }

    /**
     * Saves the pages of one public playlist longer than a page, and the answer for one that isn't
     * there, as the playlist import reads them: at most [IMPORT_PAGES] + 2 requests, signed out. Run by
     * hand with `-e melofyImportProbe <playlist id>`. Nothing is played or extracted.
     */
    @Test
    fun probeAPlaylistsPages(): Unit = runBlocking {
        val playlist = arguments.getString("melofyImportProbe")
        assumeTrue("Live probe runs only by hand", playlist != null)
        outDir.deleteRecursively()
        outDir.mkdirs()
        val http = HttpClient(OkHttp) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true })
            }
        }
        val innerTube = InnerTube(httpClient = http)
        try {
            suspend fun page(name: String, browseId: String?, next: String? = null): String? = try {
                innerTube.browse(YouTubeClient.WEB_REMIX, browseId = browseId, params = null, continuation = next, setLogin = false)
                    .bodyAsText().also { save(name, it) }
            } catch (e: Exception) {
                log("$name failed: $e")
                null
            }.also { delay(PAUSE_MS) }
            var body = page("import_page_1.json", "VL$playlist")
            for (number in 2..IMPORT_PAGES) {
                // The songs' own shelf holds its token; the page's other tokens lead to suggestions.
                val token = body?.let { TOKEN.findAll(it).lastOrNull()?.groupValues?.get(1) } ?: break
                body = page("import_page_$number.json", null, token)
            }
            page("import_expired.json", null, "4qmFsgIAexpired")
            page("import_missing.json", "VLPLmelofyNoSuchPlaylist0000000000000")
            Unit
        } finally {
            innerTube.close()
            http.close()
        }
    }

    private suspend fun probeExtraction(extractor: InnerTubeExtractor, videoId: String) {
        // Order (from bytecode): allowHls, allowSabr, allowBoundedRange, allowProgressive.
        val hints = ContentHints(wantVideo = false).withStreamCapabilities(false, false, true, true)
        val (result, took) = measureTimedValue {
            try {
                Result.success(extractor.extract(videoId, hints = hints, audioQuality = AudioQuality.HIGH))
            } catch (e: StreamResolveException) {
                Result.failure(e)
            }
        }
        val stream = result.getOrNull()
        val line = when {
            result.isFailure -> {
                val e = result.exceptionOrNull() as StreamResolveException
                "FAILED reason=${e.reason} message=${e.message}"
            }
            stream == null -> "NO_STREAM (null)"
            else -> describe(stream) + " " + checkBytes(stream)
        }
        log("video=$videoId took=${took.inWholeMilliseconds}ms $line")
    }

    private fun describe(s: ExtractedStream): String {
        val url = URL(s.audioUrl)
        return "client=${s.clientName} itag=${s.itag} mime=${s.mimeType} codecs=${s.codecs} bitrate=${s.bitrate} " +
            "length=${s.contentLengthBytes} expiresAt=${s.expiresAt} boundedRange=${s.requireBoundedRange} " +
            "chunk=${s.rangeChunkSizeBytes} useChunks=${s.useRangeChunks} sabr=${s.sabrBootstrap != null} " +
            "host=${url.host} urlHasExpire=${url.query?.contains("expire=") == true} headerNames=${s.headers.keys}"
    }

    /** Two small range requests: the start, and the middle (as a seek would). */
    private fun checkBytes(s: ExtractedStream): String {
        val middle = (s.contentLengthBytes ?: 0L) / 2
        return listOf(0L, middle).joinToString(" ") { start -> "range@$start=" + rangeRequest(s, start) }
    }

    private fun rangeRequest(s: ExtractedStream, start: Long): String = try {
        val connection = URL(s.audioUrl).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        s.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        connection.setRequestProperty("Range", "bytes=$start-${start + RANGE_BYTES - 1}")
        val code = connection.responseCode
        val read = if (code in 200..299) connection.inputStream.use { it.readBytes().size } else 0
        val type = connection.contentType
        connection.disconnect()
        "$code/$type/${read}B"
    } catch (e: Exception) {
        "error:${e.javaClass.simpleName}"
    }

    private fun firstVideoId(json: String): String? = VIDEO_ID.find(json)?.groupValues?.get(1)

    private fun save(name: String, body: String) {
        File(outDir, name).writeText(body)
        log("saved $name (${body.length} chars)")
    }

    private fun log(message: String) {
        Log.i(TAG, message)
        File(outDir, "summary.txt").appendText(message + "\n")
    }

    private companion object {
        const val TAG = "MelofyProbe"
        const val PAUSE_MS = 1_500L
        const val RANGE_BYTES = 65_536L

        /** YouTube Music's "Songs" search filter, as sent by its web client. */
        const val SONGS_FILTER = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
        val QUERIES = listOf(
            "Bohemian Rhapsody Queen",
            "Blinding Lights The Weeknd",
            "Clair de Lune Debussy",
            "Despacito Luis Fonsi",
            "Shape of You Ed Sheeran",
        )
        val VIDEO_ID = Regex("\"videoId\"\\s*:\\s*\"([A-Za-z0-9_-]{11})\"")
        const val IMPORT_PAGES = 4
        val TOKEN = Regex("\"continuationCommand\"\\s*:\\s*\\{[^}]*\"token\"\\s*:\\s*\"([^\"]+)\"")
        val MOOD = Regex("\"browseId\"\\s*:\\s*\"(FEmusic_moods_and_genres_category)\"\\s*,\\s*\"params\"\\s*:\\s*\"([^\"]+)\"")
        val ALBUM = Regex("\"browseId\"\\s*:\\s*\"(MPREb_[A-Za-z0-9_-]+)\"")
        val PLAYLIST = Regex("\"browseId\"\\s*:\\s*\"(VL[A-Za-z0-9_-]+)\"")
    }
}
