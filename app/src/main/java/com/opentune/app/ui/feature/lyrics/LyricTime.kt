package com.opentune.app.ui.feature.lyrics

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.opentune.app.playback.controller.PlaybackMoment
import com.opentune.app.ui.feature.player.PlayerProgress
import kotlin.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Where in its words the song of [state] is, or null while another song plays. Playback's own
 * clock is read again whenever playback reports something and, while [playing], for every frame
 * ([everyFrame]) or ten times a second. Nothing is read while the app is in the background.
 */
@Composable
internal fun rememberLyricTime(
    state: LyricsUiState,
    moment: () -> PlaybackMoment,
    progress: () -> PlayerProgress,
    playing: Boolean,
    everyFrame: Boolean,
): () -> Duration? {
    var position by remember(state.songId) { mutableStateOf<Duration?>(null) }
    val playhead = remember(state.songId) { LyricPlayhead() }
    val ask by rememberUpdatedState(moment)
    val reported by rememberUpdatedState(progress)
    val moving by rememberUpdatedState(playing)
    val offset by rememberUpdatedState(state.offset)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state.songId, everyFrame, lifecycle) {
        fun read() {
            val now = ask()
            position = if (now.songId == state.songId) playhead.at(now) else null
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { snapshotFlow { reported() to moving }.collect { read() } }
            launch {
                snapshotFlow { moving }.collectLatest { moves ->
                    while (moves) {
                        if (everyFrame) withInfiniteAnimationFrameNanos { } else delay(GLANCE_MILLIS)
                        read()
                    }
                }
            }
        }
    }
    return remember(state.songId) { { position?.let { it - offset } } }
}

/** Whether TalkBack (or the like) is exploring the screen by touch. */
@Composable
internal fun rememberTouchExploration(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var exploring by remember { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { exploring = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return exploring
}

private const val GLANCE_MILLIS = 100L
