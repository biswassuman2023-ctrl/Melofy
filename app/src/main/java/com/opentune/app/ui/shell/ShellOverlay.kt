package com.opentune.app.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The place over the whole app, dock and player included, for a screen to float something in. It is in
 * the same window as what lies behind it, so its glass can really show that, blurred, which a dialog
 * can't. What was opened last lies on top.
 */
@Stable
class ShellOverlay {
    private val floating = mutableStateListOf<Floating>()

    /** While true, what lies behind is hidden from TalkBack, and kept as a picture for the glass over it. */
    internal val covers: Boolean get() = floating.any { it.covers }

    internal fun add(one: Floating) {
        floating += one
    }

    internal fun remove(one: Floating) {
        floating -= one
    }

    @Composable
    internal fun Content() = floating.forEach { one -> key(one) { one.content(one.here) } }
}

@Stable
internal class Floating(val content: @Composable (here: Boolean) -> Unit) {
    var covers by mutableStateOf(false)

    /** False once whoever opened it has let it go: it only plays its way out. */
    var here by mutableStateOf(true)
}

/** Null where there is no [AppShell], as in tests and previews of one screen. */
val LocalShellOverlay = staticCompositionLocalOf<ShellOverlay?> { null }

/** Shows [content] over the whole app; without an [AppShell], where it is called. [covers]: it is open, and all that counts. */
@Composable
fun OverTheApp(covers: Boolean, content: @Composable () -> Unit) {
    val overlay = LocalShellOverlay.current ?: return content()
    val latest by rememberUpdatedState(content)
    val one = remember(overlay) { Floating { latest() } }
    DisposableEffect(one) {
        overlay.add(one)
        onDispose { overlay.remove(one) }
    }
    SideEffect { one.covers = covers }
}

/**
 * Shows [content] over the whole app for as long as this is called, and then until it says it has
 * left (`onGone`), so it can go the way it came. `here` is false while it leaves.
 */
@Composable
internal fun ShellOverlay.OverTheAppUntilGone(content: @Composable (here: Boolean, onGone: () -> Unit) -> Unit) {
    val latest by rememberUpdatedState(content)
    DisposableEffect(this) {
        lateinit var one: Floating
        one = Floating { here -> latest(here) { remove(one) } }
        one.covers = true
        add(one)
        onDispose {
            one.here = false
            one.covers = false
        }
    }
}
