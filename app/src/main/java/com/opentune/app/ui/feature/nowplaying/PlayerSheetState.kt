package com.opentune.app.ui.feature.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.Motion

/**
 * How open the player is: one number, from 0 (shrunk into the dock) to 1 (open). A finger drives it
 * directly in both directions; let go and it finishes the way it was going. It can be caught again
 * at any moment and follows the finger from where it is.
 */
@Stable
class PlayerSheetState internal constructor(open: Boolean) {
    private val settled = Animatable(if (open) 1f else 0f)

    /** Where the finger holds it, while one does. */
    private var held by mutableStateOf<Float?>(null)

    /** Read it while drawing, not while composing: it changes every frame while the player moves. */
    val progress: Float get() = held ?: settled.value

    /** Where it is going: open, or back into the dock. */
    var isOpen by mutableStateOf(open)
        private set

    /** Whether any of the player is on screen. Changes only when it starts or finishes moving. */
    val isShown: Boolean by derivedStateOf { isOpen || progress > 0f }

    /** Whether it covers the whole screen, so what lies behind it is hidden from TalkBack too. */
    val isCovering: Boolean by derivedStateOf { progress >= 1f }

    val isDragged: Boolean get() = held != null

    /** Whether the queue is open over the player; messages then sit at the foot of the screen. */
    var queueOpen by mutableStateOf(false)
        internal set

    /** Whether the lyrics are open over the player, and the top of their own glass in root pixels. */
    var lyricsOpen by mutableStateOf(false)
        internal set
    var lyricsControlsTop by mutableStateOf<Float?>(null)
        internal set

    /** Set by [openWithQueue]: the player opens with its queue already over it. */
    internal var queueAsked by mutableStateOf(false)

    /** Opens the player with the queue over it, as Home's "Up next" does. */
    suspend fun openWithQueue(effects: EffectsPolicy) {
        queueAsked = true
        open(effects)
    }

    /** The top of the player's control glass, in root pixels, so that messages can sit above it. */
    var controlsTop by mutableStateOf<Float?>(null)
        internal set

    /** How far, in pixels, a finger moves the player from shut to open. */
    var travel by mutableFloatStateOf(1f)
        internal set

    suspend fun open(effects: EffectsPolicy) = moveTo(open = true, effects)

    suspend fun close(effects: EffectsPolicy) = moveTo(open = false, effects)

    /** A finger has caught it: it stops where it is (any movement under way is left behind). */
    fun startDrag() {
        held = progress
    }

    /** The finger moved [pixels] toward opening (negative: toward the dock). */
    fun dragBy(pixels: Float) {
        held = ((held ?: progress) + pixels / travel).coerceIn(0f, 1f)
    }

    /** The finger let go at [pixelsPerSecond] toward opening: it finishes the way it was thrown. */
    suspend fun release(pixelsPerSecond: Float, effects: EffectsPolicy) {
        val from = held ?: return
        settled.snapTo(from)
        held = null
        val speed = pixelsPerSecond / travel
        moveTo(settlesOpen(from, speed), effects, speed)
    }

    /** A Back gesture in progress shrinks it, up to a quarter of the way. */
    suspend fun preview(backProgress: Float) {
        settled.snapTo(1f - BACK_PREVIEW * backProgress.coerceIn(0f, 1f))
    }

    private suspend fun moveTo(open: Boolean, effects: EffectsPolicy, speed: Float = 0f) {
        isOpen = open
        held = null
        val target = if (open) 1f else 0f
        if (effects.lessMotion) {
            settled.animateTo(target, tween(Motion.LESS_MOTION_FADE))
        } else {
            settled.animateTo(target, Motion.player(effects), initialVelocity = speed)
        }
    }

    internal companion object {
        const val BACK_PREVIEW = 0.25f

        val Saver = Saver<PlayerSheetState, Boolean>(save = { it.isOpen }, restore = { PlayerSheetState(it) })
    }
}

@Composable
fun rememberPlayerSheetState(): PlayerSheetState = rememberSaveable(saver = PlayerSheetState.Saver) { PlayerSheetState(false) }

/**
 * Whether a player let go at [progress], moving at [speed] (parts of the whole way a second, toward
 * opening), ends open. A flick decides by its direction; otherwise it goes where it would coast to.
 */
internal fun settlesOpen(progress: Float, speed: Float): Boolean = when {
    speed > FLICK -> true
    speed < -FLICK -> false
    else -> progress + speed * COAST_SECONDS >= 0.5f
}

/** Parts of the whole way a second that count as a flick. */
private const val FLICK = 1.2f

/** How far a slower release coasts on, in seconds of its speed. */
private const val COAST_SECONDS = 0.2f
