package com.opentune.app.ui.components

import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.opentune.app.ui.theme.OpenTuneTheme
import java.util.WeakHashMap

/**
 * While [active], the status bar's icons are white, because what lies under them is a darkened
 * cover (Home's hero). Afterwards they follow the theme again. The player sets its own while it
 * covers the screen, and puts back what it found.
 */
@Composable
fun WhiteStatusBarIcons(active: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val isDark = OpenTuneTheme.colors.isDark
    val themeWantsDark by rememberUpdatedState(!isDark)
    // A new theme sets the icons for itself (MainActivity), and on Android 12+ the configuration
    // then changes in place (MainActivity handles uiMode) and sets them again: both set them back.
    val uiMode = LocalConfiguration.current.uiMode
    DisposableEffect(active, isDark, uiMode, window, view) {
        val bars = WindowCompat.getInsetsController(window, view)
        // Posted, so this comes after the activity sets the theme's own icons in the same frame.
        val whiten = Runnable { bars.isAppearanceLightStatusBars = false }
        if (active) {
            holders[view] = (holders[view] ?: 0) + 1
            view.post(whiten)
        }
        onDispose {
            view.removeCallbacks(whiten)
            // Only what this changed is put back, to the theme as it is by then, and not while the
            // screen that took this one's place wants them white too.
            if (active) {
                holders[view] = (holders[view] ?: 1) - 1
                view.post { if (holders[view] == 0) bars.isAppearanceLightStatusBars = themeWantsDark }
            }
        }
    }
}

/** How many screens want white icons in each window now; two do while one gives way to the other. Main thread only. */
private val holders = WeakHashMap<View, Int>()
