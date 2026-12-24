package com.opentune.app.provider.youtube

import android.util.Log
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.opentune.app.domain.model.AudioQuality
import kotlinx.coroutines.CancellationException
import java.time.Instant
import javax.inject.Inject
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeAudioQuality

/** What YouTube returned for one song, without InnerTubeX types. */
data class YouTubeAudioStream(
    val url: String,
    val headers: Map<String, String>,
    val mimeType: String?,
    val expiresAt: Instant?,
    val contentLengthBytes: Long?,
    /** The stream must be read in bounded byte ranges, which Melofy's engine doesn't do yet. */
    val requiresBoundedRange: Boolean,
    /** YouTube's SABR streaming protocol, which Melofy's engine doesn't support. */
    val isSabr: Boolean,
    val itag: Int,
    val clientName: String,
)

/**
 * Finds an audio stream for a YouTube video id. Returns null when nothing playable was found;
 * may throw InnerTubeX's `StreamResolveException`, `InnerTubeHttpException` or an `IOException`
 * (mapped by [youTubeApiCall]).
 */
interface YouTubeStreamExtractor {
    suspend fun extract(videoId: String, quality: AudioQuality): YouTubeAudioStream?

    /** One-time setup (player configuration) that the first [extract] would otherwise do. May throw like [extract]. */
    suspend fun prewarm()
}

/**
 * [YouTubeStreamExtractor] over InnerTubeX's public [InnerTubeExtractor], used as a black box
 * (CLAUDE.md principle 1): no `TokenProvider`, so clients that need a PO token are skipped; audio
 * only; HLS and SABR off. Bounded-range and single-file streams are both allowed, the settings the
 * 3D.2 live probe measured; the playback provider then refuses any stream the engine can't play.
 * Why a song couldn't be extracted is logged here, because the error it becomes no longer says.
 */
class InnerTubeStreamExtractor @Inject constructor(
    private val extractor: InnerTubeExtractor,
) : YouTubeStreamExtractor {

    override suspend fun extract(videoId: String, quality: AudioQuality): YouTubeAudioStream? =
        try {
            extractor.extract(videoId, hints = audioOnlyHints(), audioQuality = quality.toInnerTube())?.toAudioStream()
                .also { stream -> stream.whyUnplayable()?.let { Log.w(TAG, "YouTube gave no stream to play: $it") } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "YouTube extraction failed: ${e.describeExtractionFailure()}")
            throw e
        }

    /**
     * InnerTubeX's own prewarm. Without a sign-in cookie and with its default
     * `UnavailableTokenProvider`, it only loads the player configuration and prepares the
     * library's cipher: the same requests the first [extract] makes. No token or authenticated fetch.
     */
    override suspend fun prewarm() = extractor.prewarm()

    /** A fresh instance per call: `ContentHints` keeps its stream capabilities in mutable fields. */
    private fun audioOnlyHints(): ContentHints =
        // Arguments in order: allowHls, allowSabr, allowBoundedRange, allowProgressive.
        ContentHints(wantVideo = false).withStreamCapabilities(false, false, true, true)

    private fun AudioQuality.toInnerTube(): InnerTubeAudioQuality = when (this) {
        AudioQuality.LOW -> InnerTubeAudioQuality.LOW
        AudioQuality.NORMAL -> InnerTubeAudioQuality.AUTO
        AudioQuality.HIGH, AudioQuality.LOSSLESS -> InnerTubeAudioQuality.HIGH
    }

    private fun ExtractedStream.toAudioStream() = YouTubeAudioStream(
        url = audioUrl,
        headers = headers,
        mimeType = mimeType,
        expiresAt = expiresAt?.let { Instant.ofEpochSecond(it.epochSeconds, it.nanosecondsOfSecond.toLong()) },
        contentLengthBytes = contentLengthBytes,
        requiresBoundedRange = requireBoundedRange,
        isSabr = sabrBootstrap != null,
        itag = itag,
        clientName = clientName,
    )
}

private const val TAG = "OpenTunePlayback"
