package com.opentune.app.ui.feature.nowplaying

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.PlaybackMoment
import com.opentune.app.ui.feature.lyrics.LyricPlayhead
import com.opentune.app.ui.feature.player.PlayerProgress
import kotlin.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * How far the song is, for drawing: from playback's own clock ([moment]) rather than the position
 * it reports twice a second, so a dot on the track glides. The clock is read whenever playback
 * reports something and, while [playing], as often as the dot moves about half a pixel. Nothing is
 * kept or guessed here, and nothing is read in the background. What playback reported is used while
 * the clock is on another song, or when there is no clock.
 */
@Composable
internal fun rememberLiveFraction(
    songId: SongId,
    progress: () -> PlayerProgress,
    moment: (() -> PlaybackMoment)?,
    playing: Boolean,
): () -> Float {
    var position by remember(songId) { mutableStateOf<Duration?>(null) }
    val playhead = remember(songId) { LyricPlayhead() }
    val clock by rememberUpdatedState(moment)
    val reported by rememberUpdatedState(progress)
    val moving by rememberUpdatedState(playing)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(songId, lifecycle) {
        fun read() {
            position = clock?.invoke()?.takeIf { it.songId == songId }?.let(playhead::at)
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { snapshotFlow { reported() to moving }.collect { read() } }
            launch {
                snapshotFlow { moving }.collectLatest { moves ->
                    while (moves) {
                        delay(redrawMillis(reported().duration))
                        read()
                    }
                }
            }
        }
    }
    return remember(songId) { { position?.let { reported().copy(position = it).fraction } ?: reported().fraction } }
}

/** How long the dot takes to move about half a pixel on a phone, within reason. */
internal fun redrawMillis(length: Duration?): Long =
    ((length ?: Duration.ZERO).inWholeMilliseconds / HALF_PIXELS).coerceIn(FASTEST_MILLIS, SLOWEST_MILLIS)

private const val HALF_PIXELS = 2_000L
private const val FASTEST_MILLIS = 16L
private const val SLOWEST_MILLIS = 200L
