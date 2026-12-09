package com.opentune.app.provider.resolver

import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SourceFailure

/**
 * What [PlaybackResolver] does once a song's own sources have all failed (CLAUDE.md §8.5).
 * [CatalogMatchFallback] is the app's implementation; [None] keeps the 3A behaviour.
 */
interface MatchFallback {
    suspend fun resolve(
        request: StreamRequest,
        quality: AudioQuality,
        purpose: ResolvePurpose,
        own: OwnSourcesFailed,
    ): StreamResolution

    /** No fallback: the song is unavailable as soon as its own sources fail. */
    data object None : MatchFallback {
        override suspend fun resolve(
            request: StreamRequest,
            quality: AudioQuality,
            purpose: ResolvePurpose,
            own: OwnSourcesFailed,
        ): StreamResolution = own.unavailable()
    }
}

/** The song's own sources: every ref it named ([triedRefs]) and the failure of each playable one. */
data class OwnSourcesFailed(val triedRefs: Set<ProviderRef>, val attempts: List<SourceFailure>) {
    /** The 3A answer: no playable source at all, or every source failed. */
    fun unavailable(): StreamResolution.Unavailable = unavailable(attempts)

    companion object {
        fun unavailable(attempts: List<SourceFailure>) = StreamResolution.Unavailable(
            if (attempts.isEmpty()) PlaybackFailure.NoPlayableSource else PlaybackFailure.AllSourcesFailed(attempts),
        )
    }
}
