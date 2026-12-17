package com.opentune.app.playback.sound

import androidx.media3.common.Player

/**
 * Calls [onStall] when a playing song stops to load because the connection didn't keep up, not when
 * it loads for the first time, or after a seek or another song was chosen: those come together with
 * a jump in position.
 */
internal class StallWatcher(private val onStall: () -> Unit) : Player.Listener {
    private var wasReady = false

    override fun onEvents(player: Player, events: Player.Events) {
        if (!events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) return
        val loading = player.playbackState == Player.STATE_BUFFERING
        if (loading && wasReady && player.playWhenReady && !events.contains(Player.EVENT_POSITION_DISCONTINUITY)) onStall()
        wasReady = player.playbackState == Player.STATE_READY
    }
}
