package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SourceFailure
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.api.PlaybackWarmUpCapability
import com.opentune.app.provider.api.StreamInfo
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Outcome of resolving a song to a playable stream. */
sealed interface StreamResolution {
    /** [stream] came from [ref]'s provider (possibly from the cache). */
    data class Resolved(val ref: ProviderRef, val stream: StreamInfo) : StreamResolution

    data class Unavailable(val failure: PlaybackFailure) : StreamResolution
}

/**
 * Turns a song's provider refs into a playable stream, just before playback.
 *
 * Sources are tried in playback-priority order: for each enabled provider, each of the song's
 * refs it [can play][PlaybackProvider.canPlay]. A fresh cached stream is used first. Otherwise the
 * provider gets [PROVIDER_TIMEOUT]; a `Network` error is retried [NETWORK_RETRIES] time(s) after
 * [RETRY_DELAY]. The first success wins and is cached; if every source fails, all reasons are
 * returned. Cross-provider matching (finding the same recording elsewhere) is added in 3E.
 */
@Singleton
class PlaybackResolver @Inject constructor(
    private val registry: PlaybackProviderRegistry,
    private val cache: StreamCache,
) {

    suspend fun resolve(refs: Collection<ProviderRef>, quality: AudioQuality): StreamResolution {
        val sources = sourcesFor(refs)
        if (sources.isEmpty()) return StreamResolution.Unavailable(PlaybackFailure.NoPlayableSource)

        val failures = mutableListOf<SourceFailure>()
        for ((provider, ref) in sources) {
            cache.get(ref, quality)?.let { return StreamResolution.Resolved(ref, it) }
            when (val outcome = attempt(provider, ref, quality)) {
                is Attempt.Success -> {
                    cache.put(ref, quality, outcome.stream)
                    registry.reportHealth(provider.id, ProviderHealth.Available)
                    return StreamResolution.Resolved(ref, outcome.stream)
                }
                is Attempt.Failure -> {
                    failures += outcome.failure
                    outcome.failure.healthImpact()?.let { registry.reportHealth(provider.id, it) }
                }
            }
        }
        return StreamResolution.Unavailable(PlaybackFailure.AllSourcesFailed(failures))
    }

    /** Drops cached streams for [ref], e.g. when the player was refused with HTTP 403/410. */
    fun invalidate(ref: ProviderRef) = cache.invalidate(ref)

    /**
     * Lets every enabled provider with [PlaybackWarmUpCapability] do its one-time setup, in
     * parallel, each within [WARM_UP_TIMEOUT]. Failures, timeouts and throwing providers are
     * ignored and don't change health: the first real resolve still works without a warm-up.
     * Returns the ids of the providers that warmed up successfully. Cancellation is passed on.
     */
    suspend fun warmUp(): Set<ProviderId> = coroutineScope {
        registry.enabledProviders()
            .mapNotNull { provider -> (provider as? PlaybackWarmUpCapability)?.let { provider.id to it } }
            .map { (id, warmable) -> async { id.takeIf { warmable.warmedUp() } } }
            .awaitAll()
            .filterNotNull()
            .toSet()
    }

    private suspend fun PlaybackWarmUpCapability.warmedUp(): Boolean = withTimeoutOrNull(WARM_UP_TIMEOUT) {
        val call = appResultOf { warmUp() }
        call is AppResult.Success && call.value is AppResult.Success
    } ?: false

    private suspend fun sourcesFor(refs: Collection<ProviderRef>): List<Pair<PlaybackProvider, ProviderRef>> {
        val distinctRefs = refs.distinct()
        return registry.enabledProviders().flatMap { provider ->
            distinctRefs.filter { ref -> provider.canPlaySafely(ref) }.map { provider to it }
        }
    }

    private suspend fun attempt(provider: PlaybackProvider, ref: ProviderRef, quality: AudioQuality): Attempt {
        var retriesLeft = NETWORK_RETRIES
        while (true) {
            val result = withTimeoutOrNull(PROVIDER_TIMEOUT) {
                when (val call = appResultOf { provider.resolve(ref, quality) }) {
                    is AppResult.Success -> call.value
                    is AppResult.Failure -> call
                }
            } ?: return Attempt.Failure(SourceFailure.TimedOut(ref))

            when {
                result is AppResult.Success -> return Attempt.Success(result.value)
                result is AppResult.Failure && result.error == AppError.Network && retriesLeft > 0 -> {
                    retriesLeft--
                    delay(RETRY_DELAY)
                }
                result is AppResult.Failure -> return Attempt.Failure(SourceFailure.Failed(ref, result.error))
            }
        }
    }

    /** `canPlay` must be cheap and safe; a provider that throws is skipped instead of breaking playback. */
    private fun PlaybackProvider.canPlaySafely(ref: ProviderRef): Boolean =
        runCatching { canPlay(ref) }.getOrDefault(false)

    /** "Not on this provider" says nothing about the provider's health; other failures do. */
    private fun SourceFailure.healthImpact(): ProviderHealth? = when (this) {
        is SourceFailure.TimedOut -> ProviderHealth.Degraded("Timed out")
        is SourceFailure.Failed -> if (error == AppError.NotFound) null else ProviderHealth.Degraded(error.toString())
    }

    private sealed interface Attempt {
        data class Success(val stream: StreamInfo) : Attempt
        data class Failure(val failure: SourceFailure) : Attempt
    }

    companion object {
        val PROVIDER_TIMEOUT = 10.seconds
        const val NETWORK_RETRIES = 1
        val RETRY_DELAY = 500.milliseconds
        val WARM_UP_TIMEOUT = 20.seconds
    }
}
