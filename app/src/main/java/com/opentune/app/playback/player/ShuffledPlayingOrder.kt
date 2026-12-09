package com.opentune.app.playback.player

import androidx.media3.common.C
import androidx.media3.common.Player

/** The playlist indices in shuffled playing order, read from the player's timeline. */
fun Player.shuffledPlayingOrder(): IntArray {
    val timeline = currentTimeline
    if (timeline.isEmpty) return IntArray(0)
    val order = mutableListOf<Int>()
    var index = timeline.getFirstWindowIndex(true)
    while (index != C.INDEX_UNSET && order.size < timeline.windowCount) {
        order += index
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
    }
    return order.toIntArray()
}
