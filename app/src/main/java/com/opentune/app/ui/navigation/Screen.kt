package com.opentune.app.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import com.opentune.app.ui.glass.LocalBackdrop
import com.opentune.app.ui.glass.StillBackdrop
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.flow.takeWhile

/** How the screens in the navigation graph move; null where a screen stands alone. */
internal val LocalNavMotion = staticCompositionLocalOf<NavMotion?> { null }

/**
 * A screen, whose name TalkBack says when it opens, and which moves to and from its place as
 * [NavMotion] says. A page that comes or goes carries the light behind it, so the screen under it
 * doesn't show through its words.
 */
@Composable
internal fun AnimatedVisibilityScope.Screen(name: String, content: @Composable () -> Unit) {
    val motion = LocalNavMotion.current
    val less = OpenTuneTheme.effects.lessMotion
    val entry = (LocalLifecycleOwner.current as? NavBackStackEntry)?.id
    val moving = transition.currentState != transition.targetState
    val said by transition.animateFloat({ tween(Motion.SCREENS_HELD, easing = LinearEasing) }, label = "screen") {
        if (it == EnterExitState.Visible) 1f else 0f
    }
    val place = remember { ScreenPlace(if (transition.currentState == EnterExitState.Visible) 1f else 0f) }
    LaunchedEffect(moving, less) {
        if (less) return@LaunchedEffect place.standAt(1f)
        // Under a finger it stands where the finger is, and asks for no frames while the finger rests.
        if (moving) snapshotFlow { said.takeIf { motion?.held == true } }.takeWhile { it != null }.collect { place.standAt(underFinger(it ?: 1f, arriving = transition.targetState == EnterExitState.Visible)) }
        do {
            withFrameNanos { now -> place.moveTowards(if (transition.targetState == EnterExitState.Visible) 1f else 0f, now) }
        } while (moving || !place.isThere)
        place.rest()
    }
    val behind = LocalBackdrop.current as? StillBackdrop
    val away by remember { derivedStateOf { place.shown < 1f } }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val role = motion?.roleOf(entry) ?: return@graphicsLayer
                val shown = place.shown
                alpha = role.strength(shown)
                if (role.kind == ScreenRole.Kind.TAB) translationX = role.side * (1f - shown) * TAB_SHIFT * size.width
            }
            // Not drawn again while it fades: only the layer's strength changes.
            .drawBehind { if ((moving || away) && motion?.roleOf(entry)?.kind == ScreenRole.Kind.PAGE) behind?.draw?.invoke(this, size, 1f) }
            .semantics { paneTitle = name },
    ) { content() }
}

/** Under a finger a page only dims a little; it fades once it is let go. */
private fun underFinger(said: Float, arriving: Boolean): Float = if (arriving) said * FINGER_REACH else 1f - (1f - said) * FINGER_REACH

/** A page fades over the screen under it, which stays as it is; one tab is nearly gone before the next one shows. */
private fun ScreenRole.strength(shown: Float): Float = when (kind) {
    ScreenRole.Kind.PAGE -> shown
    ScreenRole.Kind.UNDER_PAGE -> 1f
    ScreenRole.Kind.TAB -> ((shown - TAB_HIDDEN) / (1f - TAB_HIDDEN)).coerceIn(0f, 1f)
}

/**
 * Where a screen is between gone (0) and in its place (1), following where it should be like a
 * spring without a bounce. A frame counts for no more than [LONGEST_FRAME], so the time it takes to
 * build a screen delays the movement instead of swallowing its beginning.
 */
internal class ScreenPlace(first: Float) {
    var shown by mutableFloatStateOf(first)
        private set
    private var speed = 0f
    private var aim = first
    private var last = 0L

    val isThere: Boolean get() = abs(aim - shown) < CLOSE_ENOUGH && abs(speed) < SLOW_ENOUGH

    fun moveTowards(aim: Float, now: Long) {
        this.aim = aim
        // The first frame only starts the clock: the screen is seen where it begins.
        val seconds = if (last == 0L) 0f else ((now - last) / NANOS).coerceIn(0f, LONGEST_FRAME)
        last = now
        val away = shown - aim
        val pull = speed + STIFFNESS * away
        val left = exp(-STIFFNESS * seconds)
        shown = (aim + (away + pull * seconds) * left).coerceIn(0f, 1f)
        speed = (speed - STIFFNESS * pull * seconds) * left
        if (isThere) {
            shown = aim
            speed = 0f
        }
    }

    /** The movement is over; the next one starts its own clock. */
    fun rest() {
        last = 0L
    }

    /** There at once: under a finger, or in its place with less motion, where screens only fade. */
    fun standAt(place: Float) {
        shown = place.coerceIn(0f, 1f)
        aim = shown
        speed = 0f
        last = 0L
    }
}

/** The spring's own frequency: a page is all but in place after 0.35 s. */
private const val STIFFNESS = 16f
private const val LONGEST_FRAME = 1f / 30
private const val NANOS = 1_000_000_000f
private const val CLOSE_ENOUGH = 0.001f
private const val SLOW_ENOUGH = 0.02f

/** How far the Back gesture itself fades a page. */
private const val FINGER_REACH = 0.15f

/** How far a tab's screen travels, and up to where on its way it isn't seen. */
private const val TAB_SHIFT = 0.07f
private const val TAB_HIDDEN = 0.45f
