package com.opentune.app.provider.youtube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.extraction.StreamResolveException
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.provider.api.StreamInfo
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException

class YouTubePlaybackProviderTest {

    private val extractor = FakeYouTubeStreamExtractor()
    private val song = YouTubeProvider.ref("BSTsnWoslP4")
    private var healthStatus = HttpStatusCode.OK

    private fun TestScope.provider(): YouTubePlaybackProvider {
        val engine = MockEngine { respond("{}", healthStatus) }
        val innerTube = InnerTube(httpClient = createYouTubeHttpClient(engine))
        return YouTubePlaybackProvider(extractor, innerTube, StandardTestDispatcher(testScheduler))
    }

    @Test
    fun `resolves a song to its stream, headers, format and expiry`() = runTest {
        val result = provider().resolve(song, AudioQuality.HIGH)

        val expected = StreamInfo(
            uri = "https://rr1---test.googlevideo.com/videoplayback?id=BSTsnWoslP4&expire=1",
            headers = mapOf("User-Agent" to "test-agent"),
            mimeType = "audio/webm",
            expiresAt = Instant.parse("2026-12-08T10:30:00Z"),
        )
        assertEquals(AppResult.Success(expected), result)
        assertEquals(listOf("BSTsnWoslP4" to AudioQuality.HIGH), extractor.calls)
    }

    @Test
    fun `passes the requested quality to the extractor`() = runTest {
        AudioQuality.entries.forEach { provider().resolve(song, it) }

        assertEquals(AudioQuality.entries.toList(), extractor.calls.map { it.second })
    }

    @Test
    fun `plays only YouTube video ids`() = runTest {
        val provider = provider()

        assertTrue(provider.canPlay(song))
        assertTrue(provider.canPlay(YouTubeProvider.ref("-R29EvPqq_Q")))
        assertFalse(provider.canPlay(ProviderRef(ProviderId("audius"), "BSTsnWoslP4")))
        assertFalse(provider.canPlay(YouTubeProvider.ref("UCEPMVbUzImPl4p8k4LkGevA")))
        assertFalse(provider.canPlay(YouTubeProvider.ref("short")))
    }

    @Test
    fun `refuses refs it cannot play without asking YouTube`() = runTest {
        val result = provider().resolve(YouTubeProvider.ref("MPREb_eEpQf8QskKl"), AudioQuality.HIGH)

        assertEquals(AppResult.Failure(AppError.NotFound), result)
        assertTrue(extractor.calls.isEmpty())
    }

    @Test
    fun `maps every extraction failure reason`() = runTest {
        val expected = mapOf(
            StreamResolveException.Reason.NETWORK to AppError.Network,
            StreamResolveException.Reason.NO_PLAYABLE_STREAM to AppError.NotFound,
            StreamResolveException.Reason.UNAVAILABLE to AppError.NotFound,
            StreamResolveException.Reason.AGE_RESTRICTED to AppError.NotFound,
            StreamResolveException.Reason.EXPLICIT_UNSUPPORTED to AppError.NotFound,
            StreamResolveException.Reason.NO_MUSIC_VIDEO to AppError.NotFound,
            StreamResolveException.Reason.UNKNOWN to AppError.Unexpected("YouTube extraction: broken"),
        )
        assertEquals(StreamResolveException.Reason.entries.toSet(), expected.keys)
        expected.forEach { (reason, error) ->
            extractor.enqueueFailure(reason, message = "broken")
            assertEquals("for $reason", AppResult.Failure(error), provider().resolve(song, AudioQuality.HIGH))
        }
    }

    @Test
    fun `treats no stream as not found`() = runTest {
        extractor.enqueue { null }

        assertEquals(AppResult.Failure(AppError.NotFound), provider().resolve(song, AudioQuality.HIGH))
    }

    @Test
    fun `refuses streams the engine cannot play`() = runTest {
        val unplayable = listOf(
            audioStream(isSabr = true),
            audioStream(requiresBoundedRange = true),
            audioStream(mimeType = "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\""),
        )
        unplayable.forEach { stream ->
            extractor.enqueue { stream }
            assertEquals("for $stream", AppResult.Failure(AppError.NotFound), provider().resolve(song, AudioQuality.HIGH))
        }
    }

    @Test
    fun `accepts a stream with an unknown format and no expiry`() = runTest {
        extractor.enqueue { audioStream(mimeType = null, expiresAt = null) }

        val stream = (provider().resolve(song, AudioQuality.HIGH) as AppResult.Success).value

        assertEquals(null, stream.mimeType)
        assertEquals(null, stream.expiresAt)
    }

    @Test
    fun `maps transport and HTTP failures`() = runTest {
        extractor.enqueue { throw IOException("offline") }
        assertEquals(AppResult.Failure(AppError.Network), provider().resolve(song, AudioQuality.HIGH))

        extractor.enqueue { throw InnerTubeHttpException("player", HttpStatusCode.TooManyRequests) }
        assertEquals(AppResult.Failure(AppError.Network), provider().resolve(song, AudioQuality.HIGH))

        extractor.enqueue { throw InnerTubeHttpException("player", HttpStatusCode.Forbidden) }
        assertEquals(AppResult.Failure(AppError.Unexpected("HTTP 403")), provider().resolve(song, AudioQuality.HIGH))
    }

    @Test
    fun `a song to keep is its stream in the best quality with its headers`() = runTest {
        extractor.enqueue { audioStream(mimeType = "audio/mp4; codecs=\"mp4a.40.2\"") }

        val file = (provider().offline(song) as AppResult.Success).value

        assertEquals(listOf("BSTsnWoslP4" to AudioQuality.HIGH), extractor.calls)
        assertEquals("m4a", file.extension)
        assertEquals(mapOf("User-Agent" to "test-agent"), file.headers)
        assertFalse("another request may give another format", file.resumable)
        assertFalse("no address in logs", file.uri in file.toString())
        assertEquals("webm", (provider().offline(song) as AppResult.Success).value.extension)
    }

    @Test
    fun `what cannot be streamed cannot be kept`() = runTest {
        extractor.enqueue { audioStream(isSabr = true) }
        assertEquals(AppResult.Failure(AppError.NotFound), provider().offline(song))
        assertEquals(AppResult.Failure(AppError.NotFound), provider().offline(YouTubeProvider.ref("short")))
    }

    @Test
    fun `passes cancellation on`() = runTest {
        extractor.enqueue { throw CancellationException("stopped") }

        try {
            provider().resolve(song, AudioQuality.HIGH)
            fail("Cancellation must not be swallowed")
        } catch (e: CancellationException) {
            assertEquals("stopped", e.message)
        }
    }

    @Test
    fun `health follows the YouTube health check`() = runTest {
        assertEquals(ProviderHealth.Available, provider().checkHealth())

        healthStatus = HttpStatusCode.ServiceUnavailable
        assertEquals(ProviderHealth.Unavailable("network"), provider().checkHealth())
    }

    @Test
    fun `warms up through the extractor without resolving a song`() = runTest {
        val result = provider().warmUp()

        assertEquals(AppResult.Success(Unit), result)
        assertEquals(1, extractor.prewarmCalls)
        assertTrue(extractor.calls.isEmpty())
    }

    @Test
    fun `reports a failed warm-up as an error`() = runTest {
        extractor.prewarmFailure = IOException("offline")
        assertEquals(AppResult.Failure(AppError.Network), provider().warmUp())

        extractor.prewarmFailure = StreamResolveException(StreamResolveException.Reason.UNKNOWN, "config")
        assertTrue((provider().warmUp() as AppResult.Failure).error is AppError.Unexpected)
    }
}
