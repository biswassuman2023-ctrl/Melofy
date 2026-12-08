package com.opentune.app.provider.youtube

import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.metrolist.innertubex.InnerTube
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.di.PlaybackModule
import com.opentune.app.playback.player.PlayerFactory
import com.opentune.app.playback.player.toMediaItem
import com.opentune.app.playback.source.SongStreamDataSource
import com.opentune.app.playback.source.playbackFailure
import com.opentune.app.playback.testing.resolverFor
import com.opentune.app.provider.resolver.PlaybackResolver
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.Closeable
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.measureTimedValue

/**
 * Phase 3D.7 LIVE measurement (approved by the maintainer). Skipped unless run by hand with
 * `-e melofyLivePlayback true`; normal test runs never make live requests.
 *
 * It uses Melofy's own production pieces, built by hand because instrumented tests replace
 * [YouTubeModule]: the module's InnerTubeX wiring, [YouTubeCatalogProvider],
 * [YouTubePlaybackProvider], the real resolver and cache, [PlaybackModule]'s HTTP upstream and
 * [PlayerFactory]'s ExoPlayer. It measures search, the 544 px artwork, warm-up, start time
 * (cold, warmed and cached) and a seek. Stream URLs are never logged or saved.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class YouTubeLivePlaybackTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()
    private val outDir = File(instrumentation.targetContext.filesDir, "youtube-live")

    @Test
    fun measureLiveSearchArtworkAndPlayback() = runBlocking {
        assumeTrue("Live measurement runs only by hand", arguments.getString("melofyLivePlayback") == "true")
        outDir.deleteRecursively()
        outDir.mkdirs()
        log("device sdk=${Build.VERSION.SDK_INT} release=${Build.VERSION.RELEASE} model=${Build.MODEL}")
        var played = 0
        LiveGraph().use { cold ->
            val songs = search(cold)
            songs.forEach { song -> log("artwork \"${song.title}\" ${checkArtwork(song.artwork?.url)}") }
            assumeTrue("Search returned no songs", songs.isNotEmpty())
            // Cold: no warm-up, so the first resolve also loads the player configuration.
            if (measurePlayback(cold.resolver, songs[0], "cold")) played++
            LiveGraph().use { warm ->
                val (ids, took) = measureTimedValue { warm.resolver.warmUp() }
                log("warm-up ids=${ids.map { it.value }} took=${took.inWholeMilliseconds}ms")
                songs.drop(1).forEach { song ->
                    if (measurePlayback(warm.resolver, song, "warmed")) played++
                    delay(PAUSE_MS)
                }
                // Same song again: its stream comes from the in-memory cache.
                songs.getOrNull(1)?.let { if (measurePlayback(warm.resolver, it, "cached")) played++ }
            }
        }
        log("played=$played")
        assertTrue("No song played", played > 0)
    }

    private suspend fun search(graph: LiveGraph): List<Song> = QUERIES.mapNotNull { query ->
        val (result, took) = measureTimedValue { graph.catalog.search(query, setOf(SearchType.SONG), SEARCH_LIMIT) }
        val first = (result as? AppResult.Success)?.value?.songs?.firstOrNull()
        log(
            "search \"$query\" took=${took.inWholeMilliseconds}ms " +
                when (result) {
                    is AppResult.Failure -> "FAILED ${result.error}"
                    is AppResult.Success -> "songs=${result.value.songs.size} first=" + (first?.let {
                        "\"${it.title}\" by ${it.artists.map { a -> a.name }} album=${it.album?.title} " +
                            "duration=${it.duration} ref=${it.ref.externalId}"
                    } ?: "none")
                },
        )
        delay(PAUSE_MS)
        first?.toSong(SongId(UUID.randomUUID().toString()))
    }

    /** Plays [song] through the production player; returns true if it played and seeked. */
    private suspend fun measurePlayback(resolver: PlaybackResolver, song: Song, label: String): Boolean {
        val factory = SongStreamDataSource.Factory(resolver, PlaybackModule.provideStreamUpstream())
        val player = onMain { PlayerFactory(instrumentation.targetContext, factory).create() }
        try {
            val start = SystemClock.elapsedRealtime()
            onMain { player.setMediaItem(song.toMediaItem()); player.prepare(); player.play() }
            val playing = waitFor(player, start) { it.isPlaying }
                ?: return failed(player, song, label, "start")
            val progressed = waitFor(player, start) { it.currentPosition >= PROGRESS_MS }
                ?: return failed(player, song, label, "progress")
            val format = onMain { player.audioFormat }
            val durationMs = onMain { player.duration }
            val target = if (durationMs > 0) durationMs * 6 / 10 else FALLBACK_SEEK_MS
            val seekStart = SystemClock.elapsedRealtime()
            onMain { player.seekTo(target) }
            val seeked = waitFor(player, seekStart) { it.isPlaying && it.currentPosition >= target + PROGRESS_AFTER_SEEK_MS }
                ?: return failed(player, song, label, "seek")
            log(
                "$label \"${song.title}\" playing=${playing}ms progressed${PROGRESS_MS}ms=${progressed}ms " +
                    "seekTo=${target}ms resumed=${seeked}ms durationMs=$durationMs " +
                    "format=${format?.sampleMimeType}/${format?.codecs} rate=${format?.sampleRate} " +
                    "channels=${format?.channelCount} bitrate=${format?.bitrate}",
            )
            return true
        } finally {
            onMain { player.release() }
        }
    }

    /** Milliseconds from [start] until [condition] holds, or null on timeout or player error. */
    private suspend fun waitFor(player: ExoPlayer, start: Long, condition: (Player) -> Boolean): Long? {
        while (SystemClock.elapsedRealtime() - start < STEP_TIMEOUT_MS) {
            val (done, error) = onMain { condition(player) to player.playerError }
            if (done) return SystemClock.elapsedRealtime() - start
            if (error != null) return null
            delay(POLL_MS)
        }
        return null
    }

    private suspend fun failed(player: ExoPlayer, song: Song, label: String, step: String): Boolean {
        val error = onMain { player.playerError }
        // Only the error code, the failure reason and the cause type: messages may hold a URL.
        log(
            "$label \"${song.title}\" FAILED at $step error=${error?.errorCodeName} " +
                "failure=${error?.playbackFailure()} cause=${error?.cause?.javaClass?.simpleName}",
        )
        return false
    }

    private fun checkArtwork(url: String?): String {
        if (url == null) return "none"
        return try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            val code = connection.responseCode
            val bytes = if (code == 200) connection.inputStream.use { it.readBytes() } else null
            val type = connection.contentType
            connection.disconnect()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size, bounds) }
            "host=${URL(url).host} code=$code type=$type size=${bounds.outWidth}x${bounds.outHeight} " +
                "bytes=${bytes?.size}"
        } catch (e: Exception) {
            "error:${e.javaClass.simpleName}"
        }
    }

    private suspend fun <T> onMain(block: () -> T): T = withContext(Dispatchers.Main) { block() }

    private fun log(message: String) {
        Log.i(TAG, message)
        File(outDir, "summary.txt").appendText(message + "\n")
    }

    /** Melofy's YouTube pieces, wired like [YouTubeModule], with the real resolver around them. */
    private class LiveGraph : Closeable {
        val http: HttpClient = createYouTubeHttpClient(OkHttp.create())
        val innerTube = InnerTube(httpClient = http)
        val catalog = YouTubeCatalogProvider(innerTube, Dispatchers.Default)
        val playback = YouTubePlaybackProvider(
            InnerTubeStreamExtractor(YouTubeModule.provideExtractor(http, innerTube)),
            innerTube,
            Dispatchers.Default,
        )
        val resolver: PlaybackResolver = resolverFor(playback).first

        override fun close() {
            innerTube.close()
            http.close()
        }
    }

    private companion object {
        const val TAG = "MelofyLive"
        const val PAUSE_MS = 1_500L
        const val POLL_MS = 50L
        const val STEP_TIMEOUT_MS = 30_000L
        const val PROGRESS_MS = 3_000L
        const val PROGRESS_AFTER_SEEK_MS = 1_000L
        const val FALLBACK_SEEK_MS = 60_000L
        const val SEARCH_LIMIT = 5
        val QUERIES = listOf(
            "Bohemian Rhapsody Queen",
            "Blinding Lights The Weeknd",
            "Clair de Lune Debussy",
            "Despacito Luis Fonsi",
            "Shape of You Ed Sheeran",
        )
    }
}
