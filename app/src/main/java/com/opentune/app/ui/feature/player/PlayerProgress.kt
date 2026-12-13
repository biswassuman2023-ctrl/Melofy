package com.opentune.app.ui.feature.player

import androidx.compose.runtime.Immutable
import com.opentune.app.playback.controller.PlaybackState
import kotlin.time.Duration

/** How far the song has played. Read it while drawing, not while composing: it changes twice a second. */
@Immutable
data class PlayerProgress(
    val position: Duration = Duration.ZERO,
    /** Null when unknown. */
    val duration: Duration? = null,
) {
    /** From 0 to 1; 0 when the song's length isn't known. */
    val fraction: Float
        get() = if (duration == null || duration <= Duration.ZERO) 0f else (position / duration).toFloat().coerceIn(0f, 1f)
}

fun PlaybackState.toPlayerProgress() = PlayerProgress(position, duration)
