package com.opentune.app.provider.youtube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.extraction.StreamResolveException
import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.SourceFailure
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.provider.resolver.PlaybackResolver
import com.opentune.app.provider.resolver.StreamCache
import com.opentune.app.provider.resolver.StreamResolution
import com.opentune.app.testing.InMemoryPlaybackProviderSettingsRepository
import com.opentune.app.testing.MutableClock
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The YouTube playback provider inside the real 3A registry, resolver and stream cache. */
class YouTubeResolverIntegrationTest {

    private val extractor = FakeYouTubeStreamExtractor()
    private val clock = MutableClock(Instant.parse("2026-12-08T10:00:00Z"))
    private val song = YouTubeProvider.ref("BSTsnWoslP4")

    private class Setup(val resolver: PlaybackResolver, val registry: PlaybackProviderRegistry)

    private fun TestScope.setup(): Setup {
        val innerTube = InnerTube(httpClient = createYouTubeHttpClient(MockEngine { respond("{}") }))
        val provider = YouTubePlaybackProvider(extractor, innerTube, StandardTestDispatcher(testScheduler))
        val registry = PlaybackProviderRegistry(setOf(provider), InMemoryPlaybackProviderSettingsRepository())
        return Setup(PlaybackResolver(registry, StreamCache(clock)), registry)
    }

    @Test
    fun `resolves a YouTube song and marks YouTube available`() = runTest {
        val setup = setup()

        val result = setup.resolver.resolve(listOf(song), AudioQuality.HIGH)

        assertTrue(result is StreamResolution.Resolved)
        assertEquals(ProviderHealth.Available, healthOf(setup))
    }

    @Test
    fun `reuses the stream until shortly before YouTube's expiry`() = runTest {
        val resolver = setup().resolver
        // The fake's streams expire at 10:30; the cache keeps them until 60 s before that.
        resolver.resolve(listOf(song), AudioQuality.HIGH)
        clock.advance(28.minutes + 59.seconds)
        resolver.resolve(listOf(song), AudioQuality.HIGH)
        assertEquals(1, extractor.calls.size)

        clock.advance(2.seconds)
        resolver.resolve(listOf(song), AudioQuality.HIGH)
        assertEquals(2, extractor.calls.size)
    }

    @Test
    fun `extracts again after the player invalidates a refused stream`() = runTest {
        val resolver = setup().resolver
        resolver.resolve(listOf(song), AudioQuality.HIGH)

        resolver.invalidate(song)
        resolver.resolve(listOf(song), AudioQuality.HIGH)

        assertEquals(2, extractor.calls.size)
    }

    @Test
    fun `retries a network failure once`() = runTest {
        extractor.enqueueFailure(StreamResolveException.Reason.NETWORK)
        val resolver = setup().resolver

        val result = resolver.resolve(listOf(song), AudioQuality.HIGH)

        assertTrue(result is StreamResolution.Resolved)
        assertEquals(2, extractor.calls.size)
    }

    @Test
    fun `reports a song YouTube cannot play without marking YouTube unhealthy`() = runTest {
        extractor.enqueueFailure(StreamResolveException.Reason.AGE_RESTRICTED)
        val setup = setup()

        val result = setup.resolver.resolve(listOf(song), AudioQuality.HIGH)

        val expected = StreamResolution.Unavailable(
            PlaybackFailure.AllSourcesFailed(listOf(SourceFailure.Failed(song, AppError.NotFound))),
        )
        assertEquals(expected, result)
        assertEquals(1, extractor.calls.size)
        assertEquals(ProviderHealth.Unknown, healthOf(setup))
    }

    @Test
    fun `marks YouTube degraded when extraction keeps failing`() = runTest {
        repeat(2) { extractor.enqueueFailure(StreamResolveException.Reason.NETWORK) }
        val setup = setup()

        val result = setup.resolver.resolve(listOf(song), AudioQuality.HIGH)

        assertTrue(result is StreamResolution.Unavailable)
        assertTrue(healthOf(setup) is ProviderHealth.Degraded)
    }

    private suspend fun healthOf(setup: Setup): ProviderHealth =
        setup.registry.providers.first().single().health
}
