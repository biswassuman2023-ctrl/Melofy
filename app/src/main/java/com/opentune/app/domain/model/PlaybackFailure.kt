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
}
