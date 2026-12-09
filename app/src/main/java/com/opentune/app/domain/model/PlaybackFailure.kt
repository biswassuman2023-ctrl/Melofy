package com.opentune.app.domain.model

import com.opentune.app.core.common.result.AppError

/** Why one provider could not deliver a stream for one of a song's refs. */
sealed interface SourceFailure {
    val ref: ProviderRef

    /** The provider answered with an error (or threw), after any retry. */
    data class Failed(override val ref: ProviderRef, val error: AppError) : SourceFailure

    /** The provider did not answer within the resolver's time limit. */
    data class TimedOut(override val ref: ProviderRef) : SourceFailure
}

/** Why a song could not be played. Kept separate from [AppError] because only playback needs it. */
sealed interface PlaybackFailure {
    /** None of the song's refs belongs to an enabled playback provider that can play it. */
    data object NoPlayableSource : PlaybackFailure

    /** Every eligible source was tried, in priority order, and each one failed. */
    data class AllSourcesFailed(val attempts: List<SourceFailure>) : PlaybackFailure

    /**
     * The song's own sources failed (see [attempts]) and the fallback search found no recording
     * it could confidently play: one [FallbackOutcome] per searched provider, in priority order.
     * [recentlySearched] means the search was skipped because one ended this way a short time
     * ago (no-match cache); [outcomes] is then empty.
     */
    data class NoConfidentMatch(
        val attempts: List<SourceFailure>,
        val outcomes: List<FallbackOutcome>,
        val recentlySearched: Boolean = false,
    ) : PlaybackFailure

    /** The song's own sources failed and the fallback ran out of its total time budget. */
    data class FallbackTimedOut(val attempts: List<SourceFailure>) : PlaybackFailure
}

/** How the fallback search ended on one provider. */
sealed interface FallbackOutcome {
    val providerId: ProviderId

    /** The catalogue search failed (after its own error handling). The provider's health is untouched. */
    data class SearchFailed(override val providerId: ProviderId, val error: AppError) : FallbackOutcome

    /** The catalogue search did not answer within the per-provider search budget. */
    data class SearchTimedOut(override val providerId: ProviderId) : FallbackOutcome

    /** The search returned no song worth comparing. */
    data class NoCandidates(override val providerId: ProviderId) : FallbackOutcome

    /** Every candidate was rejected; [reasons] are the matcher's rejection reasons, by name. */
    data class NoConfidentCandidate(override val providerId: ProviderId, val reasons: Set<String>) : FallbackOutcome

    /** Several candidates passed, too close to tell apart, so none was trusted. */
    data class Ambiguous(override val providerId: ProviderId, val candidates: List<ProviderRef>) : FallbackOutcome

    /** A confidently matched recording could not be played. */
    data class MatchFailed(val failure: SourceFailure) : FallbackOutcome {
        override val providerId: ProviderId get() = failure.ref.providerId
    }
}
