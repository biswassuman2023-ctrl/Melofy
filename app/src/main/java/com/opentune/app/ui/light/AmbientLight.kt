package com.opentune.app.ui.light

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntSize
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.roundToInt

/** The light of the current cover, fading from the last one when the song changes. */
@Stable
class AmbientLight(first: CoverLight?) {
    /** What is on screen, back to front. Only a fade in progress has more than one. */
    private var layers by mutableStateOf(listOf(Layer(first, Animatable(1f))))

    /** True while any cover's light is on screen. */
    internal val isShowing: Boolean get() = layers.any { it.light != null }

    /** Fades to [light], or to no colour when it is null. Cut short, it stays as far as it got. */
    suspend fun show(light: CoverLight?, effects: EffectsPolicy) {
        val layer = layers.last().takeIf { it.light === light }
            ?: Layer(light, Animatable(0f)).also { layers = layers + it }
        layer.fade.animateTo(1f, Motion.fade(Motion.SONG_CHANGE, effects))
        layers = listOf(layer)
    }

    /** Draws the light over [size], dimmed or lifted so that text on it can be read. */
    internal fun draw(
        scope: DrawScope,
        size: Size,
        colors: OpenTuneColors,
        saturation: Float = 1f,
        upsideDown: Boolean = false,
    ) = layers.forEach { layer ->
        val alpha = layer.fade.value
        val light = layer.light
        if (light == null) {
            scope.drawRect(colors.field, size = size, alpha = alpha)
            scope.drawRect(patchOfLight(colors, size), size = size, alpha = alpha)
        } else {
            val tone = ambientTone(light.brightest, light.darkest, colors.isDark, saturation)
            scope.drawCover(light, size, tone.asFilter(), alpha, upsideDown)
        }
    }

    private class Layer(val light: CoverLight?, val fade: Animatable<Float, *>)
}

private fun DrawScope.drawCover(
    light: CoverLight,
    size: Size,
    tone: ColorFilter,
    alpha: Float,
    upsideDown: Boolean,
) = scale(scaleX = 1f, scaleY = if (upsideDown) -1f else 1f, pivot = Offset(0f, size.height / 2)) {
    drawImage(
        image = light.picture,
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
        colorFilter = tone,
        filterQuality = FilterQuality.Medium,
    )
}

/** With no cover: a soft patch of light at the top, so the screen isn't one flat colour. */
private fun patchOfLight(colors: OpenTuneColors, size: Size) = Brush.radialGradient(
    0f to colors.text.copy(alpha = 0.09f),
    1f to colors.text.copy(alpha = 0f),
    center = Offset(size.width * 0.8f, 0f),
    radius = maxOf(1f, size.width * 1.2f),
)

/** An [AmbientLight] that follows [light]. */
@Composable
fun rememberAmbientLight(light: CoverLight?): AmbientLight {
    val ambient = remember { AmbientLight(light) }
    val effects = OpenTuneTheme.effects
    LaunchedEffect(ambient, light) { ambient.show(light, effects) }
    return ambient
}
