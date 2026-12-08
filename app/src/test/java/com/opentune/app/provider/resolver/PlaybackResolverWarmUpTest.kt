package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.testing.FakePlaybackProvider
import com.opentune.app.testing.FakeWarmingPlaybackProvider
import com.opentune.app.testing.InMemoryPlaybackProviderSettingsRepository
import com.opentune.app.testing.MutableClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

class PlaybackResolverWarmUpTest {

    private fun resolver(
        vararg providers: PlaybackProvider,
        settings: Map<ProviderId, ProviderSetting> = emptyMap(),
    ): Pair<PlaybackResolver, PlaybackProviderRegistry> {
        val registry = PlaybackProviderRegistry(providers.toSet(), InMemoryPlaybackProviderSettingsRepository(settings))
        return PlaybackResolver(registry, StreamCache(MutableClock(Instant.parse("2026-12-08T10:00:00Z")))) to registry
    }

    @Test
    fun `warms up every enabled provider that supports it`() = runTest {
        val first = FakeWarmingPlaybackProvider("first")
        val second = FakeWarmingPlaybackProvider("second")
        val plain = FakePlaybackProvider("plain")

        val warmed = resolver(first, second, plain).first.warmUp()

        assertEquals(setOf(first.id, second.id), warmed)
        assertEquals(1, first.warmUpCalls)
        assertEquals(1, second.warmUpCalls)
        assertTrue(plain.resolveCalls.isEmpty())
    }

    @Test
    fun `skips disabled providers`() = runTest {
        val disabled = FakeWarmingPlaybackProvider("off")

        val warmed = resolver(disabled, settings = mapOf(disabled.id to ProviderSetting(enabled = false, priority = 100)))
            .first.warmUp()

        assertTrue(warmed.isEmpty())
        assertEquals(0, disabled.warmUpCalls)
    }

    @Test
    fun `a failing provider does not stop the others and keeps its health`() = runTest {
        val failing = FakeWarmingPlaybackProvider("failing").apply { warmUpResult = AppResult.Failure(AppError.Network) }
        val throwing = FakeWarmingPlaybackProvider("throwing").apply { warmUpThrows = IllegalStateException("boom") }
        val working = FakeWarmingPlaybackProvider("working")
        val (resolver, registry) = resolver(failing, throwing, working)

        val warmed = resolver.warmUp()

        assertEquals(setOf(working.id), warmed)
        registry.providers.first().forEach { assertEquals(ProviderHealth.Unknown, it.health) }
    }

    @Test
    fun `runs warm-ups in parallel and gives up on a slow one`() = runTest {
        val slow = FakeWarmingPlaybackProvider("slow").apply { warmUpDelay = 60.seconds }
        val quick = FakeWarmingPlaybackProvider("quick").apply { warmUpDelay = 5.seconds }

        val warmed = resolver(slow, quick).first.warmUp()

        assertEquals(setOf(quick.id), warmed)
        assertEquals(PlaybackResolver.WARM_UP_TIMEOUT.inWholeMilliseconds, currentTime)
    }

    @Test
    fun `cancelling the warm-up cancels the providers' work`() = runTest {
        val slow = FakeWarmingPlaybackProvider("slow").apply { warmUpDelay = 10.seconds }
        val resolver = resolver(slow).first
        var outcome: Throwable? = null

        val job = launch { runCatching { resolver.warmUp() }.onFailure { outcome = it } }
        advanceTimeBy(1.seconds)
        job.cancel()
        runCurrent()

        assertTrue(outcome is CancellationException)
        assertEquals(1, slow.warmUpCalls)
    }
}
