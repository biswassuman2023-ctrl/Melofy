package com.opentune.app.ui.mascot

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withTimeoutOrNull

/** The mascot on this page, which its settings may ask to react; null on pages without one. */
val LocalMascot = staticCompositionLocalOf<MascotState?> { null }

/** One mascot on the screen. */
@Stable
class MascotState internal constructor() {
    internal val motion = MascotMotion()

    /** Changes with each step, so that whoever draws the mascot draws it again, and nobody else. */
    internal var frame by mutableLongStateOf(0L)
        private set
    private val calls = Channel<Unit>(Channel.CONFLATED)

    fun react(gesture: Gesture) {
        motion.react(gesture)
        calls.trySend(Unit)
    }

    /**
     * Keeps it moving. Every frame is used only while it does something; its slow breathing gets
     * thirty a second, and once it rests, or wants less motion, it waits to be called.
     */
    internal suspend fun live() {
        var last = withFrameNanos { it }
        while (true) {
            val now = when {
                motion.isBusy -> withFrameNanos { it }
                motion.still -> {
                    calls.receive()
                    withFrameNanos { it }.also { last = it }
                }
                else -> {
                    withTimeoutOrNull(if (motion.isResting) RESTING_MILLIS else SLOW_MILLIS) { calls.receive() }
                    withInfiniteAnimationFrameNanos { it }
                }
            }
            motion.step((now - last) / NANOS)
            last = now
            frame++
        }
    }

    private companion object {
        /** A little under two frames of a 60 Hz screen, so that it moves on every second one. */
        const val SLOW_MILLIS = 20L

        /** Its longest step (0.064 s) counts each time, so resting slows its blinking, which suits it. */
        const val RESTING_MILLIS = 60L
        const val NANOS = 1_000_000_000f
    }
}

/**
 * A mascot that wakes when it appears, or with [peeks] comes up from under an edge. It moves only
 * while the app is on screen and [seen] says it can be seen.
 */
@Composable
fun rememberMascot(peeks: Boolean = false, seen: () -> Boolean = { true }): MascotState {
    val still = OpenTuneTheme.effects.lessMotion
    val state = remember { MascotState().apply { motion.still = still; motion.asleep(below = peeks) } }
    val canBeSeen by rememberUpdatedState(seen)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, still) {
        if (state.motion.still != still) state.motion.still = still
        if (!still) state.react(Gesture.WAKE)
    }
    LaunchedEffect(state, lifecycle, still) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { canBeSeen() }.collectLatest { if (it) state.live() }
        }
    }
    return state
}

/** The mascot is happy each time [done] becomes true while the page is open. */
@Composable
fun CheerWhen(done: Boolean) {
    val mascot = LocalMascot.current ?: return
    val before = remember { booleanArrayOf(done) }
    LaunchedEffect(done) {
        if (done && !before[0]) mascot.react(Gesture.HAPPY)
        before[0] = done
    }
}
