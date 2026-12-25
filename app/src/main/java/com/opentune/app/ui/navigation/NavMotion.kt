package com.opentune.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.Motion

private typealias Between = AnimatedContentTransitionScope<NavBackStackEntry>

/** The part a screen plays while one takes another's place. A tab comes from a [side] (1 is the right). */
internal data class ScreenRole(val kind: Kind, val side: Int = 1) {
    enum class Kind { PAGE, UNDER_PAGE, TAB }
}

/**
 * How screens follow one another. There are two movements, each the same forwards and backwards:
 *
 * - **A page** (a mood, an album, a list, Settings) fades in over the screen it was opened from, which
 *   stands still, and Back fades it away again. Under a finger it dims a little first.
 * - **A tab** is a neighbour: its screen comes the way the dock's light travels, a short way only.
 *
 * The navigation library only keeps both screens alive long enough ([Motion.SCREENS_HELD]); where they
 * are is worked out in [Screen] by a spring that can't lose time while a new screen is being built.
 * With less motion both are a plain fade.
 */
@Stable
class NavMotion {
    /** Whether text, and so forwards, runs from the right. */
    internal var rightToLeft = false

    /** A finger is holding the Back gesture, so screens stand where it says. */
    internal var held by mutableStateOf(false)
        private set
    private var heldPair: Pair<String, String>? = null
    private val tabs = mutableMapOf<String, TopLevelDestination>()
    private val roles = mutableMapOf<String, ScreenRole>()

    /** The screen [entry] belongs to [tab]: a mood's page belongs to whichever tab opened it. */
    fun belongs(entry: String, tab: TopLevelDestination) {
        tabs.putIfAbsent(entry, tab)
    }

    /** Another screen has become the current one: a finger, if there was one, has let go. */
    internal fun arrived() {
        held = false
    }

    internal fun roleOf(entry: String?): ScreenRole? = roles[entry]

    internal fun forwards(scope: Between) {
        held = false
        if (!sideways(scope)) lay(page = scope.targetState, under = scope.initialState)
    }

    internal fun back(scope: Between) {
        // Let go by a finger, they go on the way they were going.
        if (heldPair == scope.pair()) return
        held = false
        if (!sideways(scope)) lay(page = scope.initialState, under = scope.targetState)
    }

    internal fun backByGesture(scope: Between) {
        held = true
        heldPair = scope.pair()
        lay(page = scope.initialState, under = scope.targetState)
    }

    /** Whether the two screens belong to different tabs; then both know which way to go. */
    private fun sideways(scope: Between): Boolean {
        val steps = scope.steps()
        if (steps == 0) return false
        val way = if (steps > 0) end() else -end()
        roles[scope.targetState.id] = ScreenRole(ScreenRole.Kind.TAB, way)
        roles[scope.initialState.id] = ScreenRole(ScreenRole.Kind.TAB, -way)
        return true
    }

    private fun lay(page: NavBackStackEntry, under: NavBackStackEntry) {
        roles[page.id] = ScreenRole(ScreenRole.Kind.PAGE)
        roles[under.id] = ScreenRole(ScreenRole.Kind.UNDER_PAGE)
    }

    private fun end() = if (rightToLeft) -1 else 1

    private fun Between.pair() = initialState.id to targetState.id

    /** How many tabs lie between the two screens, to the end (negative: to the start); 0 within one tab. */
    private fun Between.steps(): Int {
        val from = initialState.tab() ?: return 0
        val to = targetState.tab() ?: return 0
        return to.ordinal - from.ordinal
    }

    private fun NavBackStackEntry.tab() = destination.ownTab() ?: tabs[id]
}

/** Keeps a screen for as long as the movement may take, or fades it with less motion. */
internal fun arriving(effects: EffectsPolicy): EnterTransition =
    if (effects.lessMotion) fadeIn(tween(Motion.TAB_FADE)) else fadeIn(tween(Motion.SCREENS_HELD), initialAlpha = 1f)

internal fun leaving(effects: EffectsPolicy): ExitTransition =
    if (effects.lessMotion) fadeOut(tween(Motion.TAB_FADE)) else fadeOut(tween(Motion.SCREENS_HELD), targetAlpha = 1f)

/** The tab a screen belongs to by itself: a tab's own screen, or one of the Library's pages. */
internal fun NavDestination.ownTab(): TopLevelDestination? =
    TopLevelDestination.entries.firstOrNull { hasRoute(it.route::class) }
        ?: TopLevelDestination.LIBRARY.takeIf { isLibraryPage(this) }
