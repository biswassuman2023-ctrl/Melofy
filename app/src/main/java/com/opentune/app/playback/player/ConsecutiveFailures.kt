package com.opentune.app.playback.player

/** What to do after a failed song (D-3F-2). */
sealed interface FailureDecision {
    /** Move on to the next song, keeping play/pause as it was. */
    data object SkipToNext : FailureDecision

    /** Stay on the failed song; Play retries it. */
    data class Stop(val reason: StopReason) : FailureDecision
}

enum class StopReason {
    /** A network or unknown problem: skipping wouldn't help. */
    NOT_SONG_LEVEL,

    /** [ConsecutiveFailures.limit] songs in a row failed. */
    TOO_MANY_FAILURES,

    /** The failed song was the last one (repeat off). */
    END_OF_QUEUE,
}

/**
 * Counts song-level failures in a row. Song-level failures are skipped until [limit] in a row
 * (the [limit]th stops); a song reaching READY resets the count. Network and unknown problems
 * stop at once and leave the count alone. Stopping after [limit] resets the count, so a manual
 * retry starts afresh. Not thread-safe: used on the player's thread only.
 */
class ConsecutiveFailures(val limit: Int = DEFAULT_LIMIT) {
    init {
        require(limit >= 1) { "limit must be at least 1" }
    }

    var count: Int = 0
        private set

    fun onSongReady() {
        count = 0
    }

    fun onFailure(kind: PlaybackProblemKind, hasNext: Boolean): FailureDecision {
        if (!kind.isSongLevel) return FailureDecision.Stop(StopReason.NOT_SONG_LEVEL)
        count++
        return when {
            count >= limit -> {
                count = 0
                FailureDecision.Stop(StopReason.TOO_MANY_FAILURES)
            }
            !hasNext -> FailureDecision.Stop(StopReason.END_OF_QUEUE)
            else -> FailureDecision.SkipToNext
        }
    }

    companion object {
        const val DEFAULT_LIMIT = 3
    }
}
