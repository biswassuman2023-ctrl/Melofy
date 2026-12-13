package com.opentune.app.ui.theme

import androidx.compose.animation.core.animate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.opentune.app.ui.light.CoverColours
import kotlin.math.roundToInt

private val LocalOpenTuneColors = compositionLocalOf { openTuneColors(isDark = true) }

/**
 * Melofy's look: its own colours and type, tinted by the current song's [cover], never the phone's
 * wallpaper colours.
 */
@Composable
fun OpenTuneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    effects: EffectsPolicy = EffectsPolicy(),
    cover: CoverColours? = null,
    content: @Composable () -> Unit,
) {
    val target = remember(darkTheme, cover) { openTuneColors(darkTheme, cover) }
    val colors = fadingColors(target, effects)
    val materialColors = remember(target) { target.toMaterialColors() }
    CompositionLocalProvider(
        LocalOpenTuneColors provides colors,
        LocalEffectsPolicy provides effects,
    ) {
        MaterialTheme(colorScheme = materialColors, typography = MaterialTypography, content = content)
    }
}

/**
 * [content] in the colours of another [cover]: a song shown apart from the one playing, such as
 * the top search result. Its own glass edges then glow in its own colours, while the rest of the
 * screen keeps the playing song's. A song without a cover's light is drawn in neutral colours.
 */
@Composable
fun InCoverColours(cover: CoverColours?, content: @Composable () -> Unit) {
    val isDark = LocalOpenTuneColors.current.isDark
    val colors = remember(isDark, cover) { openTuneColors(isDark, cover) }
    CompositionLocalProvider(LocalOpenTuneColors provides colors, content = content)
}

/** [target], reached by a fade when only the cover changed. Another theme takes effect at once. */
@Composable
private fun fadingColors(target: OpenTuneColors, effects: EffectsPolicy): OpenTuneColors {
    val fade = remember { ColorFade(target) }
    LaunchedEffect(target) { fade.to(target, effects) }
    return if (fade.colors.isDark == target.isDark) fade.colors else target
}

private class ColorFade(first: OpenTuneColors) {
    var colors by mutableStateOf(first)
        private set

    suspend fun to(target: OpenTuneColors, effects: EffectsPolicy) {
        val start = colors
        if (start.isDark != target.isDark) {
            colors = target
        } else if (start != target) {
            animate(0f, 1f, animationSpec = Motion.fade(Motion.SONG_CHANGE, effects)) { done, _ ->
                colors = lerp(start, target, (done * FADE_STEPS).roundToInt() / FADE_STEPS)
            }
            colors = target
        }
    }
}

/**
 * Each step draws everything on screen again, so there are fewer of them than frames. The light
 * behind it all fades smoothly by itself, which hides them.
 */
private const val FADE_STEPS = 12f

/** The look in use where this is read. */
object OpenTuneTheme {
    val colors: OpenTuneColors
        @Composable @ReadOnlyComposable get() = LocalOpenTuneColors.current

    val effects: EffectsPolicy
        @Composable @ReadOnlyComposable get() = LocalEffectsPolicy.current
}
