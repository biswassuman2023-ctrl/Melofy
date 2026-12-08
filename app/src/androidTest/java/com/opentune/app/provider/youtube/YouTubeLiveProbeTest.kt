package com.opentune.app.provider.youtube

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
    }
}
