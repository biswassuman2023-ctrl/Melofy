package com.opentune.app.playback.sound

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Pauses the service's player when the [SleepTimer] is due, then forgets the timer. Only a pause:
 * Play goes on from there. While playing, the player's wake lock keeps the timer's clock running.
 */
@OptIn(UnstableApi::class)
internal class SleepStopper(
    private val player: ExoPlayer,
    private val timer: SleepTimer,
    scope: CoroutineScope,
) : Player.Listener {

    private val job = scope.launch {
        timer.state.collectLatest { at ->
            player.pauseAtEndOfMediaItems = at == SleepAt.EndOfSong
            if (at is SleepAt.Time) {
                while (true) {
                    val left = timer.remaining() ?: return@collectLatest
                    if (!left.isPositive()) break
                    delay(left)
                }
                player.pause()
                timer.cancel()
            }
        }
    }

    /** A timer that ran out while paused with the phone asleep must not stop a Play pressed later. */
    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying && timer.remaining()?.isPositive() == false) timer.cancel()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) timer.cancel()
    }

    /** The queue's last song ended: there is nothing left to stop. */
    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED && timer.state.value == SleepAt.EndOfSong) timer.cancel()
    }

    fun release() {
        job.cancel()
        timer.cancel()
    }
}
