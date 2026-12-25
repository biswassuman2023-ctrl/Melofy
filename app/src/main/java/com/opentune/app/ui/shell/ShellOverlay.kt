package com.opentune.app.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * One place over the whole app, dock included, for a screen to float something in. It is in the same
 * window as what lies behind it, so its glass can really show that, blurred, which a dialog can't.
 */
@Stable
class ShellOverlay {
    internal var content by mutableStateOf<(@Composable () -> Unit)?>(null)

    /** While true, what lies behind is hidden from TalkBack. */
    internal var covers by mutableStateOf(false)
}

/** Null where there is no [AppShell], as in tests and previews of one screen. */
val LocalShellOverlay = staticCompositionLocalOf<ShellOverlay?> { null }

/** Shows [content] over the whole app; without an [AppShell], where it is called. [covers]: it is open, and all that counts. */
@Composable
fun OverTheApp(covers: Boolean, content: @Composable () -> Unit) {
    val overlay = LocalShellOverlay.current ?: return content()
    val latest by rememberUpdatedState(content)
    DisposableEffect(overlay) {
        val shown: @Composable () -> Unit = { latest() }
        overlay.content = shown
        onDispose {
            if (overlay.content === shown) {
                overlay.content = null
                overlay.covers = false
            }
        }
    }
    SideEffect { overlay.covers = covers }
}
