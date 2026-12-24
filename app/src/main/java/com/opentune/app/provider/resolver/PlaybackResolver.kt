package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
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
import kotlinx.coroutines.withTimeoutOrNull

/** Outcome of resolving a song to a playable stream. */
sealed interface StreamResolution {
    /** [stream] came from [ref]'s provider (possibly from the cache), found as [via] says. */
    data class Resolved(
        val ref: ProviderRef,
        val stream: StreamInfo,
        val via: ResolvedVia = ResolvedVia.Direct,
    ) : StreamResolution

    data class Unavailable(val failure: PlaybackFailure) : StreamResolution
}

/** How the playing ref was found. */
sealed interface ResolvedVia {
    /** One of the song's own refs. */
    data object Direct : ResolvedVia

    /** A recording the matcher accepted on another provider; [saved] = an earlier, stored match. */
    data class Matched(val confidence: Double, val saved: Boolean) : ResolvedVia

    /** The user's own server, because they prefer it ([ServerFirst]). */
    data object Preferred : ResolvedVia
}

/** Why a song is being resolved. */
enum class ResolvePurpose {
    /** Playback is starting: own refs, then saved matches, then a fallback search. */
    PLAY,

    /** The one refresh after HTTP 403/404/410: own refs and saved matches only, never a new search. */
    REFRESH,
}

/**
 * Turns a song's provider refs into a playable stream, just before playback.
 *
 * Sources are tried in playback-priority order: for each enabled provider, each of the song's
 * refs it [can play][PlaybackProvider.canPlay], by the rules of [SourceAttempts]. The first success
 * wins and is cached. If every own source fails, a [StreamRequest] goes on to [fallback]
 * (CLAUDE.md §8.5): saved matches, then, only for [ResolvePurpose.PLAY] with match metadata, a
 * search for the same recording on other providers.
 */
@Singleton
class PlaybackResolver @Inject constructor(
    private val registry: PlaybackProviderRegistry,
    private val cache: StreamCache,
    private val fallback: MatchFallback,
    /** Asked by the player before [resolve], which knows nothing of it. */
    val preferred: PreferredSource,
) {
    /** Without anything preferred. */
    constructor(registry: PlaybackProviderRegistry, cache: StreamCache, fallback: MatchFallback) : this(registry, cache, fallback, PreferredSource.None)

    /** A resolver for the song's own refs only (3A behaviour, used by tests and hand-wired players). */
    constructor(registry: PlaybackProviderRegistry, cache: StreamCache) : this(registry, cache, MatchFallback.None)

    private val attempts = SourceAttempts(registry, cache)

    /** A source's name for people. */
    fun nameOf(ref: ProviderRef): String = registry.nameOf(ref.providerId)

    /** Resolves [request]: its own refs, then [fallback] (see [ResolvePurpose]). */
    suspend fun resolve(
        request: StreamRequest,
        quality: AudioQuality,
        purpose: ResolvePurpose = ResolvePurpose.PLAY,
    ): StreamResolution {
        val own = attempts.firstSuccess(sourcesFor(request.refs), quality)
        if (own.ref != null && own.stream != null) return StreamResolution.Resolved(own.ref, own.stream)
        return fallback.resolve(request, quality, purpose, OwnSourcesFailed(request.refs.toSet(), own.failures))
    }

    /** Resolves the song's own [refs] only; no fallback. */
    suspend fun resolve(refs: Collection<ProviderRef>, quality: AudioQuality): StreamResolution {
        val own = attempts.firstSuccess(sourcesFor(refs), quality)
        if (own.ref != null && own.stream != null) return StreamResolution.Resolved(own.ref, own.stream)
        return OwnSourcesFailed(refs.toSet(), own.failures).unavailable()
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

    companion object {
        val PROVIDER_TIMEOUT = 10.seconds
        const val NETWORK_RETRIES = 1
        val RETRY_DELAY = 500.milliseconds
        val WARM_UP_TIMEOUT = 20.seconds
    }
}
