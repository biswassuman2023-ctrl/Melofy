package com.opentune.app.playback.player

import android.os.Handler
import android.util.Log
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.service.PlaybackServiceEvents
import com.opentune.app.playback.source.InvalidSongUriException
import com.opentune.app.playback.source.StreamUnavailableException

/**
 * Lives on the service's player, so it works with or without a UI (notification, Bluetooth,
 * lock screen). When a song fails ([onPlayerError]) it classifies the error ([PlaybackProblems]),
 * reports it to [events] and asks [failures] what to do:
 *
 * - song-level failure: move to the next song (Media3's next index, where repeat ONE counts as
 *   OFF, so a failing song never loops) and prepare it; play/pause stays as the user left it;
 * - network or unknown failure, the third song-level failure in a row, or a failed last song:
 *   stay on the song in Media3's error state. Play prepares it again (a retry).
 *
 * A song reaching READY resets the count. Each error is handled once, and only if it is still
 * the player's current error when the posted handling runs (no double skips). It never acts on
 * normal completion. Logs song ids and error kinds only, never stream URLs.
 */
class FailedItemRecovery(
    private val player: Player,
    private val events: PlaybackServiceEvents,
    private val failures: ConsecutiveFailures = ConsecutiveFailures(),
) : Player.Listener {

    private val handler = Handler(player.applicationLooper)
    private var lastHandled: PlaybackException? = null

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) {
            failures.onSongReady()
            events.onSongReady()
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        if (error === lastHandled) return
        lastHandled = error
        handler.post { handle(error) }
    }

    /** Drops pending handling; call before the player is released. */
    fun release() = handler.removeCallbacksAndMessages(null)

    private fun handle(error: PlaybackException) {
        if (player.playerError !== error) return // already retried, skipped or replaced
        val evidence = error.evidence()
        val kind = PlaybackProblems.classify(error.errorCode, evidence)
        val decision = failures.onFailure(kind, hasNext = player.hasNextMediaItem())
        val songId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }?.let(::SongId)
        events.reportProblem(
            PlaybackProblem(
                songId = songId,
                kind = kind,
                failure = (evidence as? ErrorEvidence.Unavailable)?.failure,
                stoppedPlayback = decision is FailureDecision.Stop,
                errorCode = error.errorCode,
            ),
        )
        Log.w(TAG, "Song $songId failed: $kind (${error.errorCodeName}) → $decision")
        if (decision == FailureDecision.SkipToNext) {
            player.seekToNextMediaItem()
            player.prepare()
        }
    }

    private companion object {
        const val TAG = "OpenTunePlayback"
    }
}

/** What the cause chain says beyond Media3's error code. */
internal fun PlaybackException.evidence(): ErrorEvidence {
    for (cause in generateSequence<Throwable>(this) { it.cause }) {
        when (cause) {
            is StreamUnavailableException -> return ErrorEvidence.Unavailable(cause.failure)
            is InvalidSongUriException -> return ErrorEvidence.InvalidSongUri
            is InvalidResponseCodeException -> return ErrorEvidence.HttpStatus(cause.responseCode)
        }
    }
    return ErrorEvidence.None
}
