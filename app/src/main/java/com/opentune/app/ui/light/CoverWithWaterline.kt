package com.opentune.app.ui.light

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.glass.LocalBackdrop
import com.opentune.app.ui.glass.StillBackdrop
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.ceil

/**
 * A square [cover] at the top and, below it, its reflection in still water, filling the space
 * given. The reflection is only drawn: touch and TalkBack don't meet it. [content] lies over both.
 * [topShade] (0 to 1) is how much the top of the cover is darkened for the status bar and the button over it.
 * [coverAlignment] places the cover: centred, or at the start edge in the landscape player.
 */
@Composable
fun CoverWithWaterline(
    light: AmbientLight,
    coverSize: Dp,
    cover: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    topShade: () -> Float = { 1f },
    coverAlignment: Alignment = Alignment.TopCenter,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val colors = rememberUpdatedState(OpenTuneTheme.colors)
    val backdrop = remember(light, coverSize) {
        StillBackdrop { size, saturation ->
            drawWater(light, size, coverSize.toPx(), colors.value, saturation)
            drawVeils(coverSize.toPx(), size, colors.value)
        }
    }
    val reflection = rememberGraphicsLayer()
    Box(
        modifier
            .onGloballyPositioned { backdrop.place = it }
            .drawBehind { drawWater(light, size, coverSize.toPx(), colors.value) },
    ) {
        Box(
            modifier = Modifier
                .align(coverAlignment)
                .size(coverSize)
                .drawWithContent {
                    reflection.record { this@drawWithContent.drawContent() }
                    drawLayer(reflection)
                    drawRect(Brush.verticalGradient(*TopFade, endY = TopFadeDepth.toPx()), alpha = topShade().coerceIn(0f, 1f))
                    drawSharpReflection(reflection)
                },
            content = cover,
        )
        Box(Modifier.matchParentSize().drawBehind { drawVeils(coverSize.toPx(), size, colors.value) })
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Box(Modifier.matchParentSize(), content = content)
        }
    }
}

/** The blurred part of the reflection: the cover's light, upside down below the [line]. */
private fun DrawScope.drawWater(
    light: AmbientLight,
    size: Size,
    line: Float,
    colors: OpenTuneColors,
    saturation: Float = 1f,
) {
    clipRect(right = size.width, bottom = line) { light.draw(this, Size(size.width, line), colors, saturation) }
    translate(top = line) {
        val water = Size(size.width, maxOf(1f, size.height - line))
        light.draw(this, water, colors, saturation, upsideDown = true)
    }
}

/** The first stretch below the line, where the cover can still be made out. */
private fun DrawScope.drawSharpReflection(cover: GraphicsLayer) {
    val line = size.height
    val depth = ceil(SharpDepth.toPx())
    val area = Rect(0f, line, size.width, line + depth)
    val canvas = drawContext.canvas
    canvas.saveLayer(area, Paint())
    clipRect(area.left, area.top, area.right, area.bottom) {
        scale(scaleX = 1f, scaleY = -1f, pivot = Offset(0f, line)) { drawLayer(cover) }
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Black.copy(alpha = SHARPNESS),
                1f to Color.Transparent,
                startY = line,
                endY = line + depth,
            ),
            topLeft = area.topLeft,
            size = Size(area.width, area.height + 1f), // past the clip, or its edge would show
            blendMode = BlendMode.DstIn,
        )
    }
    canvas.restore()
}

/** The theme's own colour over the water, so that text below the line can be read. */
private fun DrawScope.drawVeils(line: Float, size: Size, colors: OpenTuneColors) {
    waterVeils(colors).forEach { veil ->
        val depth = veil.last().first.toPx()
        drawRect(
            brush = Brush.verticalGradient(
                *veil.map { (at, color) -> at.toPx() / depth to color }.toTypedArray(),
                startY = line,
                endY = line + depth,
            ),
            topLeft = Offset(0f, line),
            size = Size(size.width, maxOf(0f, size.height - line)),
        )
    }
}

/** Colours at distances below the waterline, back to front. */
internal fun waterVeils(colors: OpenTuneColors): List<List<Pair<Dp, Color>>> {
    fun deep(alpha: Float) = colors.fieldDeep.copy(alpha = alpha)
    fun pale(alpha: Float) = colors.field.copy(alpha = alpha)
    val water = listOf(0.dp to deep(0f), 18.dp to deep(0.62f), 40.dp to deep(0.58f), 200.dp to deep(0.52f), 440.dp to deep(0.72f))
    if (colors.isDark) return listOf(water)
    val behindTitle = listOf(0.dp to pale(0f), 58.dp to pale(0f), 110.dp to pale(0.55f), 156.dp to pale(0.55f), 208.dp to pale(0f))
    return listOf(water, behindTitle)
}

/** Darkens the top of the cover, for the status bar and the button over it. */
private val TopFade = arrayOf(
    0f to Color.Black.copy(alpha = 0.66f),
    0.55f to Color.Black.copy(alpha = 0.50f),
    1f to Color.Transparent,
)
private val TopFadeDepth = 150.dp
private val SharpDepth = 58.dp
private const val SHARPNESS = 0.9f
