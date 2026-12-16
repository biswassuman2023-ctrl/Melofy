package com.opentune.app.ui.feature.lyrics

import com.opentune.app.playback.controller.PlaybackMoment
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Smooths what playback reports without ever keeping time itself. Media3 corrects its position now
 * and then by a few milliseconds backwards; taken as it is, a word would flicker. So a small step
 * back is held until playback has caught up, while a jump, or another song, is followed at once.
 */
class LyricPlayhead {
    private var last: PlaybackMoment? = null

    fun at(moment: PlaybackMoment): Duration {
        val before = last
        val correction = before != null && before.songId == moment.songId && before.jumps == moment.jumps &&
            moment.position < before.position && before.position - moment.position < LARGEST_CORRECTION
        val shown = if (correction) checkNotNull(before).position else moment.position
        last = moment.copy(position = shown)
        return shown
    }

    private companion object {
        val LARGEST_CORRECTION = 1.seconds
    }
}
