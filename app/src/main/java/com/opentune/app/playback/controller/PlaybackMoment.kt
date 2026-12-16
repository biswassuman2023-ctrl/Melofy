package com.opentune.app.playback.controller

import com.opentune.app.domain.model.SongId
import kotlin.time.Duration

/**
 * Where playback is at this very moment, straight from Media3's own clock. Unlike the half-second
 * position in [PlaybackState] it can be read for every frame.
 */
data class PlaybackMoment(
    val songId: SongId? = null,
    val position: Duration = Duration.ZERO,
    /** Whether the song is moving on by itself: not while paused, buffering or stopped. */
    val advancing: Boolean = false,
    /** Goes up each time playback jumps (a seek, another song, the song starting again). */
    val jumps: Int = 0,
)
