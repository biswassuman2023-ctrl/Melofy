package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SourceFailure
import com.opentune.app.provider.api.LosslessPlaybackCapability
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.api.StreamInfo
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Plays one source by the 3A rules (CLAUDE.md §8.4), shared by the song's own refs, saved matches
 * and new matches: a fresh cached stream first; otherwise the provider gets
 * [PlaybackResolver.PROVIDER_TIMEOUT], a `Network` error is retried [PlaybackResolver.NETWORK_RETRIES]
 * time(s) after [PlaybackResolver.RETRY_DELAY]; a success is cached and marks the provider
 * `Available`; timeouts and errors other than `NotFound` mark it `Degraded`. Cancellation is passed on.
 */
internal class SourceAttempts(
    private val registry: PlaybackProviderRegistry,
    private val cache: StreamCache,
) {

    sealed interface Outcome {
        data class Success(val stream: StreamInfo) : Outcome
        data class Failure(val failure: SourceFailure) : Outcome
    }

    /** The first source that plays, or every failure in order. */
    data class FirstSuccess(val ref: ProviderRef?, val stream: StreamInfo?, val failures: List<SourceFailure>)

    suspend fun firstSuccess(sources: List<Pair<PlaybackProvider, ProviderRef>>, quality: AudioQuality): FirstSuccess {
        val failures = mutableListOf<SourceFailure>()
        for ((provider, ref) in sources) {
            when (val outcome = tryOne(provider, ref, quality)) {
                is Outcome.Success -> return FirstSuccess(ref, outcome.stream, failures)
                is Outcome.Failure -> failures += outcome.failure
            }
        }
        return FirstSuccess(null, null, failures)
    }

    suspend fun tryOne(provider: PlaybackProvider, ref: ProviderRef, wanted: AudioQuality): Outcome {
        // Only a source that really has lossless is asked for it.
        val quality = if (wanted == AudioQuality.LOSSLESS && provider !is LosslessPlaybackCapability) AudioQuality.HIGH else wanted
        cache.get(ref, quality)?.let { return Outcome.Success(it) }
        return when (val outcome = attempt(provider, ref, quality)) {
            is Outcome.Success -> {
                cache.put(ref, quality, outcome.stream)
                registry.reportHealth(provider.id, ProviderHealth.Available)
                outcome
            }
            is Outcome.Failure -> {
                outcome.failure.healthImpact()?.let { registry.reportHealth(provider.id, it) }
                outcome
            }
        }
    }

    private suspend fun attempt(provider: PlaybackProvider, ref: ProviderRef, quality: AudioQuality): Outcome {
        var retriesLeft = PlaybackResolver.NETWORK_RETRIES
        while (true) {
            val result = withTimeoutOrNull(PlaybackResolver.PROVIDER_TIMEOUT) {
                when (val call = appResultOf { provider.resolve(ref, quality) }) {
                    is AppResult.Success -> call.value
                    is AppResult.Failure -> call
                }
            } ?: return Outcome.Failure(SourceFailure.TimedOut(ref))

            when {
                result is AppResult.Success -> return Outcome.Success(result.value)
                result is AppResult.Failure && result.error == AppError.Network && retriesLeft > 0 -> {
                    retriesLeft--
                    delay(PlaybackResolver.RETRY_DELAY)
                }
                result is AppResult.Failure -> return Outcome.Failure(SourceFailure.Failed(ref, result.error))
            }
        }
    }

    /** "Not on this provider" says nothing about the provider's health; other failures do. */
    private fun SourceFailure.healthImpact(): ProviderHealth? = when (this) {
        is SourceFailure.TimedOut -> ProviderHealth.Degraded("Timed out")
        is SourceFailure.Failed -> if (error == AppError.NotFound) null else ProviderHealth.Degraded(error.toString())
    }
}

/** `canPlay` must be cheap and safe; a provider that throws is skipped instead of breaking playback. */
internal fun PlaybackProvider.canPlaySafely(ref: ProviderRef): Boolean =
    runCatching { canPlay(ref) }.getOrDefault(false)
