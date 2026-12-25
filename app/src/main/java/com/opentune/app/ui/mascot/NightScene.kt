package com.opentune.app.ui.mascot

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.opentune.app.ui.light.CoverColours
import com.opentune.app.ui.theme.InCoverColours

/** The mascot's own light, blue going to violet, as a cover would give it: it tints Settings' colours. */
private val MascotColours = CoverColours(hue = 274f, chroma = 0.12f, secondHue = 218f, secondChroma = 0.12f)

/** [content] in the mascot's light instead of the playing song's. */
@Composable
fun InMascotLight(content: @Composable () -> Unit) = InCoverColours(MascotColours, content)

/** What lies on the night round the mascot. It is the same in both themes, because the mascot is made of light. */
object NightColours {
    val Top = Color(0xFF070816)
    val Middle = Color(0xFF10102B)
    val Low = Color(0xFF1B1645)
    val Blue = Color(0xFF2F6BFF)
    val Violet = Color(0xFF6C3BE8)
    val Pool = Color(0xFF8FB4FF)
    val Words = Color.White
    val QuietWords = Color.White.copy(alpha = 0.78f)
}

/**
 * Night, with the mascot's light in it: blue above and behind it, and violet low on the other side.
 * [mascot] is where its middle stands, as parts of the size.
 */
fun Modifier.nightScene(mascot: Offset): Modifier = drawWithCache {
    val sky = Brush.verticalGradient(0f to NightColours.Top, 0.55f to NightColours.Middle, 1f to NightColours.Low)
    val middle = Offset(size.width * mascot.x, size.height * mascot.y)
    val reach = maxOf(size.width, size.height)
    val blue = glow(NightColours.Blue, 0.34f, middle, reach * 0.62f)
    val violet = glow(NightColours.Violet, 0.42f, Offset(size.width * (0.92f - mascot.x), size.height * 1.05f), reach * 0.7f)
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
