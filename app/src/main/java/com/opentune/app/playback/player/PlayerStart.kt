package com.opentune.app.playback.player

import androidx.media3.common.Player

/** Plays the current item: prepares it again after an error (a retry) and restarts it after the end. */
internal fun Player.start() {
    if (playbackState == Player.STATE_IDLE) prepare()
    if (playbackState == Player.STATE_ENDED) seekToDefaultPosition()
    play()
}
