package com.opentune.app.ui.mascot

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.opentune.app.domain.model.SettingsColour
import com.opentune.app.ui.light.CoverColours
import com.opentune.app.ui.theme.InCoverColours
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.roundToInt

/** The mascot's own light, blue going to violet, as a cover would give it: it tints Settings' colours. */
private val MascotColours = CoverColours(hue = 274f, chroma = 0.12f, secondHue = 218f, secondChroma = 0.12f)

/** The light chosen for Settings, and the colours of the playing song, which it may follow. */
val LocalSettingsColour = staticCompositionLocalOf { SettingsColour.BLUE }
val LocalPlayingCover = staticCompositionLocalOf<CoverColours?> { null }

/** The night round the mascot, and the light the mascot is made of (null: its own). */
val LocalNight = compositionLocalOf { Night.Own }
val LocalMascotTint = staticCompositionLocalOf<MascotTint?> { null }

/** [content] in the mascot's light, as chosen in Settings, instead of the playing song's. */
@Composable
fun InMascotLight(content: @Composable () -> Unit) {
    val choice = LocalSettingsColour.current
    val cover = LocalPlayingCover.current
    val tint = remember(choice, cover) { MascotTint.of(choice, cover) }
    val target = remember(tint) { tint?.let(Night.Own::turned) ?: Night.Own }
    val night = fading(target)
    CompositionLocalProvider(LocalNight provides night, LocalMascotTint provides tint) {
        InCoverColours(tint?.cover ?: MascotColours, content)
    }
}

/** Another night comes as a fade, in a few steps, because each one draws the page again. */
@Composable
private fun fading(target: Night): Night {
    var shown by remember { mutableStateOf(target) }
    val effects = OpenTuneTheme.effects
    LaunchedEffect(target) {
        val start = shown
        if (start == target) return@LaunchedEffect
        animate(0f, 1f, animationSpec = Motion.fade(Motion.SONG_CHANGE, effects)) { done, _ -> shown = start.towards(target, (done * 12f).roundToInt() / 12f) }
        shown = target
    }
    return shown
}

/** What lies on the night round the mascot. It is the same in both themes, because the mascot is made of light. */
object NightColours {
    val Words = Color.White
    val QuietWords = Color.White.copy(alpha = 0.78f)
}

/** The night's own colours: the sky from top to bottom, the two lights in it, and the light on the ground. */
@Immutable
data class Night(val top: Color, val middle: Color, val low: Color, val blue: Color, val violet: Color, val pool: Color) {

    fun turned(by: MascotTint) = Night(by.turned(top), by.turned(middle), by.turned(low), by.turned(blue), by.turned(violet), by.turned(pool))

    fun towards(other: Night, share: Float) = Night(
        lerp(top, other.top, share), lerp(middle, other.middle, share), lerp(low, other.low, share),
        lerp(blue, other.blue, share), lerp(violet, other.violet, share), lerp(pool, other.pool, share),
    )

    companion object {
        val Own = Night(
            top = Color(0xFF070816), middle = Color(0xFF10102B), low = Color(0xFF1B1645),
            blue = Color(0xFF2F6BFF), violet = Color(0xFF6C3BE8), pool = Color(0xFF8FB4FF),
        )
    }
}

/**
 * Night, with the mascot's light in it: blue above and behind it, and violet low on the other side.
 * [mascot] is where its middle stands, as parts of the size.
 */
fun Modifier.nightScene(mascot: Offset, night: Night): Modifier = drawWithCache {
    val sky = Brush.verticalGradient(0f to night.top, 0.55f to night.middle, 1f to night.low)
    val middle = Offset(size.width * mascot.x, size.height * mascot.y)
    val reach = maxOf(size.width, size.height)
    val blue = glow(night.blue, 0.34f, middle, reach * 0.62f)
    val violet = glow(night.violet, 0.42f, Offset(size.width * (0.92f - mascot.x), size.height * 1.05f), reach * 0.7f)
    onDrawBehind {
        drawRect(sky)
        drawRect(violet)
        drawRect(blue)
    }
}

/** Light that thins out as light does, without a ring where it ends. */
internal fun glow(color: Color, strength: Float, at: Offset, reach: Float) = Brush.radialGradient(
    0f to color.copy(alpha = strength),
    0.25f to color.copy(alpha = strength * 0.62f),
    0.55f to color.copy(alpha = strength * 0.2f),
    0.8f to color.copy(alpha = strength * 0.05f),
    1f to Color.Transparent.copy(alpha = 0f),
    center = at,
    radius = reach.coerceAtLeast(1f),
)
