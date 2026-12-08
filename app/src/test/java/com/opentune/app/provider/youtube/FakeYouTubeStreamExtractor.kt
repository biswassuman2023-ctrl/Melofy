package com.opentune.app.provider.youtube

import com.metrolist.innertubex.extraction.StreamResolveException
import com.opentune.app.domain.model.AudioQuality
import java.time.Instant

/**
 * [YouTubeStreamExtractor] that answers from a queue. Each entry returns a stream or null, or
 * throws (e.g. a [StreamResolveException]); when the queue is empty it returns [audioStream].
 */
internal class FakeYouTubeStreamExtractor : YouTubeStreamExtractor {
    val calls = mutableListOf<Pair<String, AudioQuality>>()
    var prewarmCalls = 0
        private set
    /** Thrown by [prewarm] when set. */
    var prewarmFailure: Throwable? = null
    private val answers = ArrayDeque<() -> YouTubeAudioStream?>()

    fun enqueue(answer: () -> YouTubeAudioStream?) = answers.addLast(answer)
    fun enqueueFailure(reason: StreamResolveException.Reason, message: String = "test") =
        enqueue { throw StreamResolveException(reason, message) }

    override suspend fun extract(videoId: String, quality: AudioQuality): YouTubeAudioStream? {
        calls += videoId to quality
        val answer = answers.removeFirstOrNull() ?: return audioStream(videoId)
        return answer()
    }

    override suspend fun prewarm() {
        prewarmCalls++
        prewarmFailure?.let { throw it }
    }
}

internal fun audioStream(
    videoId: String = "BSTsnWoslP4",
    expiresAt: Instant? = Instant.parse("2026-12-08T10:30:00Z"),
    mimeType: String? = "audio/webm; codecs=\"opus\"",
    requiresBoundedRange: Boolean = false,
    isSabr: Boolean = false,
) = YouTubeAudioStream(
    url = "https://rr1---test.googlevideo.com/videoplayback?id=$videoId&expire=1",
    headers = mapOf("User-Agent" to "test-agent"),
    mimeType = mimeType,
    expiresAt = expiresAt,
    contentLengthBytes = 5_954_015,
    requiresBoundedRange = requiresBoundedRange,
    isSabr = isSabr,
    itag = 251,
    clientName = "VISIONOS",
)
