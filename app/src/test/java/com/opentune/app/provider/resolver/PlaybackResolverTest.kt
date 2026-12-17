package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.MatchMetadata
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SourceFailure
import com.opentune.app.provider.api.LosslessPlaybackCapability
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.testing.FakePlaybackProvider
import com.opentune.app.testing.InMemoryPlaybackProviderSettingsRepository
import com.opentune.app.testing.MutableClock
import com.opentune.app.testing.ref
import com.opentune.app.testing.streamFor
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PlaybackResolverTest {

    private val alpha = FakePlaybackProvider("alpha")
    private val beta = FakePlaybackProvider("beta")
    private val clock = MutableClock()
    private val alphaSong = ref("alpha", "a1")
    private val betaSong = ref("beta", "b1")
    private val quality = AudioQuality.HIGH

    @Test
    fun `song without refs has no playable source`() = runTest {
        assertEquals(unavailable(PlaybackFailure.NoPlayableSource), resolver(alpha).resolve(emptyList(), quality))
    }

    @Test
    fun `only a source that really has lossless is asked for it`() = runTest {
        val lossy = FakePlaybackProvider("alpha")
        val lossless = object : PlaybackProvider by beta, LosslessPlaybackCapability {}
        resolver(lossy).resolve(listOf(alphaSong), AudioQuality.LOSSLESS)
        resolver(lossless).resolve(listOf(betaSong), AudioQuality.LOSSLESS)

        assertEquals(listOf(alphaSong to AudioQuality.HIGH), lossy.resolveCalls)
        assertEquals(listOf(betaSong to AudioQuality.LOSSLESS), beta.resolveCalls)
    }

    @Test
    fun `lossless and high share one stream where there is no lossless`() = runTest {
        val resolver = resolver(alpha)
        resolver.resolve(listOf(alphaSong), AudioQuality.LOSSLESS)
        resolver.resolve(listOf(alphaSong), AudioQuality.HIGH)
        assertEquals(1, alpha.resolveCalls.size)
    }

    @Test
    fun `refs of unregistered providers have no playable source`() = runTest {
        assertEquals(
            unavailable(PlaybackFailure.NoPlayableSource),
            resolver(alpha).resolve(listOf(ref("zeta", "z1")), quality),
        )
    }

    @Test
    fun `refs of providers disabled for playback are not used`() = runTest {
        val resolver = resolver(alpha, settings = mapOf(alpha.id to ProviderSetting(enabled = false, priority = 1)))

        assertEquals(unavailable(PlaybackFailure.NoPlayableSource), resolver.resolve(listOf(alphaSong), quality))
        assertTrue(alpha.resolveCalls.isEmpty())
    }

    @Test
    fun `highest priority provider among the song's refs is used`() = runTest {
        val resolver = resolver(alpha, beta, settings = mapOf(beta.id to ProviderSetting(enabled = true, priority = 1)))

        val result = resolver.resolve(listOf(alphaSong, betaSong), quality)

        assertEquals(StreamResolution.Resolved(betaSong, streamFor(betaSong)), result)
        assertTrue(alpha.resolveCalls.isEmpty())
    }

    @Test
    fun `a stream request resolves its refs exactly like a plain ref list`() = runTest {
        val resolver = resolver(alpha, beta, settings = mapOf(beta.id to ProviderSetting(enabled = true, priority = 1)))
        val request = StreamRequest(
            songId = SongId("song-1"),
            refs = listOf(alphaSong, betaSong),
            match = MatchMetadata("Song", listOf("Artist"), duration = 200.seconds),
        )

        val result = resolver.resolve(request, quality)

        assertEquals(StreamResolution.Resolved(betaSong, streamFor(betaSong)), result)
        assertTrue(alpha.resolveCalls.isEmpty())
        assertEquals(
            unavailable(PlaybackFailure.NoPlayableSource),
            resolver.resolve(request.copy(refs = listOf(ref("zeta", "z1"))), quality),
        )
    }

    @Test
    fun `falls back to the next source when the first cannot play the song`() = runTest {
        alpha.enqueue(AppResult.Failure(AppError.NotFound))
        val resolver = resolver(alpha, beta)

        val result = resolver.resolve(listOf(alphaSong, betaSong), quality)

        assertEquals(StreamResolution.Resolved(betaSong, streamFor(betaSong)), result)
        assertEquals(1, alpha.resolveCalls.size)
    }

    @Test
    fun `not found does not mark the provider unhealthy but success marks it available`() = runTest {
        alpha.enqueue(AppResult.Failure(AppError.NotFound))
        val registry = registry(alpha, beta)

        PlaybackResolver(registry, StreamCache(clock)).resolve(listOf(alphaSong, betaSong), quality)

        assertEquals(
            listOf(ProviderHealth.Unknown, ProviderHealth.Available),
            registry.providers.first().map { it.health },
        )
    }

    @Test
    fun `every failure is reported in order when no source works`() = runTest {
        alpha.enqueue(AppResult.Failure(AppError.NotFound))
        beta.enqueue(AppResult.Failure(AppError.Unexpected("HTTP 401")))

        val result = resolver(alpha, beta).resolve(listOf(alphaSong, betaSong), quality)

        assertEquals(
            unavailable(
                PlaybackFailure.AllSourcesFailed(
                    listOf(
                        SourceFailure.Failed(alphaSong, AppError.NotFound),
                        SourceFailure.Failed(betaSong, AppError.Unexpected("HTTP 401")),
                    ),
                ),
            ),
            result,
        )
    }

    @Test
    fun `a network error is retried once after a short delay`() = runTest {
        alpha.enqueue(AppResult.Failure(AppError.Network))

        val result = resolver(alpha).resolve(listOf(alphaSong), quality)

        assertEquals(StreamResolution.Resolved(alphaSong, streamFor(alphaSong)), result)
        assertEquals(2, alpha.resolveCalls.size)
        assertEquals(PlaybackResolver.RETRY_DELAY.inWholeMilliseconds, currentTime)
    }

    @Test
    fun `a repeated network error fails the source and degrades the provider`() = runTest {
        alpha.enqueue(AppResult.Failure(AppError.Network), AppResult.Failure(AppError.Network))
        val registry = registry(alpha)

        val result = PlaybackResolver(registry, StreamCache(clock)).resolve(listOf(alphaSong), quality)

        assertEquals(
            unavailable(PlaybackFailure.AllSourcesFailed(listOf(SourceFailure.Failed(alphaSong, AppError.Network)))),
            result,
        )
        assertEquals(2, alpha.resolveCalls.size)
        assertTrue(registry.providers.first().single().health is ProviderHealth.Degraded)
    }

    @Test
    fun `other errors are not retried`() = runTest {
        alpha.enqueue(AppResult.Failure(AppError.NotFound))

        resolver(alpha).resolve(listOf(alphaSong), quality)

        assertEquals(1, alpha.resolveCalls.size)
    }

    @Test
    fun `a slow provider times out and the next source is used`() = runTest {
        alpha.resolveDelay = PlaybackResolver.PROVIDER_TIMEOUT + 1.seconds
        val registry = registry(alpha, beta)

        val result = PlaybackResolver(registry, StreamCache(clock)).resolve(listOf(alphaSong, betaSong), quality)

        assertEquals(StreamResolution.Resolved(betaSong, streamFor(betaSong)), result)
        assertEquals(PlaybackResolver.PROVIDER_TIMEOUT.inWholeMilliseconds, currentTime)
        assertTrue(registry.providers.first().first().health is ProviderHealth.Degraded)
    }

    @Test
    fun `a timeout is reported as such`() = runTest {
        alpha.resolveDelay = PlaybackResolver.PROVIDER_TIMEOUT + 1.seconds

        val result = resolver(alpha).resolve(listOf(alphaSong), quality)

        assertEquals(unavailable(PlaybackFailure.AllSourcesFailed(listOf(SourceFailure.TimedOut(alphaSong)))), result)
    }

    @Test
    fun `a provider that throws is treated as a failed source`() = runTest {
        alpha.resolveThrows = IllegalStateException("bug")

        val result = resolver(alpha, beta).resolve(listOf(alphaSong, betaSong), quality)

        assertEquals(StreamResolution.Resolved(betaSong, streamFor(betaSong)), result)
    }

    @Test
    fun `a provider whose canPlay throws is skipped`() = runTest {
        alpha.canPlayThrows = IllegalStateException("bug")

        val result = resolver(alpha, beta).resolve(listOf(alphaSong, betaSong), quality)

        assertEquals(StreamResolution.Resolved(betaSong, streamFor(betaSong)), result)
        assertTrue(alpha.resolveCalls.isEmpty())
    }

    @Test
    fun `cancellation is passed on, not turned into a failure`() = runTest {
        alpha.resolveThrows = CancellationException("stopped")

        try {
            resolver(alpha, beta).resolve(listOf(alphaSong, betaSong), quality)
            fail("Expected CancellationException")
        } catch (expected: CancellationException) {
            assertTrue(beta.resolveCalls.isEmpty())
        }
    }

    @Test
    fun `a cached stream is reused without asking the provider again`() = runTest {
        val resolver = resolver(alpha)

        resolver.resolve(listOf(alphaSong), quality)
        val second = resolver.resolve(listOf(alphaSong), quality)

        assertEquals(StreamResolution.Resolved(alphaSong, streamFor(alphaSong)), second)
        assertEquals(1, alpha.resolveCalls.size)
    }

    @Test
    fun `an expired stream is resolved again`() = runTest {
        val expiresAt = clock.now.plus(5.minutes.toJavaDuration())
        alpha.enqueue(AppResult.Success(streamFor(alphaSong, expiresAt)))
        val resolver = resolver(alpha)

        resolver.resolve(listOf(alphaSong), quality)
        clock.advance(5.minutes)
        val second = resolver.resolve(listOf(alphaSong), quality)

        assertEquals(StreamResolution.Resolved(alphaSong, streamFor(alphaSong)), second)
        assertEquals(2, alpha.resolveCalls.size)
    }

    @Test
    fun `invalidating a ref forces a fresh resolve`() = runTest {
        val resolver = resolver(alpha)

        resolver.resolve(listOf(alphaSong), quality)
        resolver.invalidate(alphaSong)
        resolver.resolve(listOf(alphaSong), quality)

        assertEquals(2, alpha.resolveCalls.size)
    }

    @Test
    fun `the requested quality is passed on and cached separately`() = runTest {
        val resolver = resolver(alpha)

        resolver.resolve(listOf(alphaSong), AudioQuality.LOW)
        resolver.resolve(listOf(alphaSong), AudioQuality.HIGH)

        assertEquals(listOf(alphaSong to AudioQuality.LOW, alphaSong to AudioQuality.HIGH), alpha.resolveCalls)
    }

    @Test
    fun `several refs of one provider are tried in the given order and duplicates once`() = runTest {
        val second = ref("alpha", "a2")
        alpha.enqueue(AppResult.Failure(AppError.NotFound))

        val result = resolver(alpha).resolve(listOf(alphaSong, alphaSong, second), quality)

        assertEquals(StreamResolution.Resolved(second, streamFor(second)), result)
        assertEquals(listOf(alphaSong, second), alpha.resolveCalls.map { it.first })
    }

    private fun registry(
        vararg providers: PlaybackProvider,
        settings: Map<ProviderId, ProviderSetting> = emptyMap(),
    ) = PlaybackProviderRegistry(providers.toSet(), InMemoryPlaybackProviderSettingsRepository(settings))

    private fun resolver(
        vararg providers: PlaybackProvider,
        settings: Map<ProviderId, ProviderSetting> = emptyMap(),
    ) = PlaybackResolver(registry(*providers, settings = settings), StreamCache(clock))

    private fun unavailable(failure: PlaybackFailure) = StreamResolution.Unavailable(failure)
}
