package com.opentune.app.ui.feature.search

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.opentune.app.ui.glass.LocalBackdrop
import com.opentune.app.ui.glass.StillBackdrop
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.ambientTone
import com.opentune.app.ui.light.ambientVeil
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The top result's cover lighting Search: its blurred light washes down from the top of the
 * screen, strongest where the result sits and gone before the dock. Glass in [content] (the
 * field) shows it too, so the field takes the cover's colour. Only Search changes: the rest of the
 * app keeps the playing song's light. The light is toned exactly like the shell's own, so text on
 * it stays readable on any cover, and it is drawn from the small picture made once per cover,
 * never blurred live. It fades in and out with the results (at once with less motion).
 */
@Composable
internal fun CoverWash(light: CoverLight?, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val colors = rememberUpdatedState(OpenTuneTheme.colors)
    val effects = OpenTuneTheme.effects
    val behind = LocalBackdrop.current as? StillBackdrop
    var drawn by remember { mutableStateOf<Wash?>(null) }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(light) {
        val fade = Motion.fade<Float>(Motion.SONG_CHANGE, effects)
        if (drawn != null && drawn?.light != light) shown.animateTo(0f, fade)
        drawn = light?.let { Wash(it) }
        if (light != null) shown.animateTo(1f, fade)
    }
    val backdrop = remember(behind) {
        behind?.let { under ->
            StillBackdrop { size, saturation ->
                under.draw(this, size, saturation)
                drawn?.draw(this, size, colors.value, shown.value)
            }
        }
    }
    CompositionLocalProvider(LocalBackdrop provides (backdrop ?: behind)) {
        Box(
            modifier = modifier
                .onGloballyPositioned { backdrop?.place = it }
                .drawBehind { drawn?.draw(this, size, colors.value, shown.value) },
            content = content,
        )
    }
}

/**
 * A cover's light as a pool centred on the featured cover, with everything that makes it safe to
 * read on baked into its small picture once (per cover and per colours): the shell's tone, so a
 * white cover never glares, and the screen's own veil over it, exactly as over the shell's light.
 * So the screen draws one stretched picture, with no layer or filter, even while it scrolls.
 */
private class Wash(val light: CoverLight) {
    private var baked: ImageBitmap? = null
    private var bakedFor: OpenTuneColors? = null

    fun draw(scope: DrawScope, size: Size, colors: OpenTuneColors, shown: Float) {
        if (shown <= 0f) return
        val picture = baked?.takeIf { bakedFor == colors } ?: bake(colors).also {
            baked = it
            bakedFor = colors
        }
        scope.drawImage(
            image = picture,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.roundToInt(), (size.height * WASH_DEPTH).roundToInt()),
            alpha = shown,
        )
    }

    private fun bake(colors: OpenTuneColors): ImageBitmap {
        val strength = if (colors.isDark) WASH_DARK else WASH_LIGHT
        val saturation = if (colors.isDark) SATURATION_DARK else SATURATION_LIGHT
        val tone = ambientTone(light.brightest, light.darkest, colors.isDark, saturation).values
        val veil = ambientVeil(colors)
        val source = light.picture.asAndroidBitmap()
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        for (row in 0 until height) {
            val y = row / (height - 1f).coerceAtLeast(1f)
            // The veil is laid over the whole screen; the wash covers its top WASH_DEPTH.
            val over = veilAt(veil, y * WASH_DEPTH)
            for (column in 0 until width) {
                val x = column / (width - 1f).coerceAtLeast(1f)
                val i = row * width + column
                pixels[i] = washPixel(pixels[i], tone, over, strength * washAlpha(x, y))
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

/** One pixel of the wash: toned, the veil over it, and [alpha] strong. */
private fun washPixel(pixel: Int, tone: FloatArray, veil: Color, alpha: Float): Int {
    val r = (pixel shr RED_SHIFT and BYTE).toFloat()
    val g = (pixel shr GREEN_SHIFT and BYTE).toFloat()
    val b = (pixel and BYTE).toFloat()
    fun channel(row: Int, under: Float): Int {
        val toned = (tone[row * 5] * r + tone[row * 5 + 1] * g + tone[row * 5 + 2] * b + tone[row * 5 + 4]).coerceIn(0f, 255f)
        return (under * 255f * veil.alpha + toned * (1f - veil.alpha)).roundToInt().coerceIn(0, BYTE)
    }
    val a = (alpha.coerceIn(0f, 1f) * BYTE).roundToInt()
    return (a shl ALPHA_SHIFT) or (channel(0, veil.red) shl RED_SHIFT) or (channel(1, veil.green) shl GREEN_SHIFT) or channel(2, veil.blue)
}

/** The veil's colour [at] a height of the screen (0 at the top, 1 at the bottom). */
private fun veilAt(stops: List<Pair<Float, Color>>, at: Float): Color {
    if (at <= stops.first().first) return stops.first().second
    stops.zipWithNext().forEach { (from, to) ->
        if (at <= to.first) return lerp(from.second, to.second, (at - from.first) / (to.first - from.first))
    }
    return stops.last().second
}

/**
 * How strong the wash is at a point of it (x across, y down, both 0 to 1): a pool round the
 * featured cover, wide enough to reach the field above it and the first rows below, and gone
 * before the screen's right edge and the dock, so the playing song's light still shows around it.
 */
private fun washAlpha(x: Float, y: Float): Float {
    val dx = (x - POOL_X) / POOL_WIDTH
    val dy = (y - POOL_Y) / POOL_HEIGHT
    return smooth((1f - sqrt(dx * dx + dy * dy)).coerceIn(0f, 1f))
}

private fun smooth(t: Float) = t * t * (3f - 2f * t)

/**
 * A copy of this picture faded by [alpha] at each point (x and y from 0 to 1, from the top left),
 * and turned upside down when [upsideDown]. The picture is small (160 px), so this is quick.
 */
internal fun ImageBitmap.fadedBy(upsideDown: Boolean = false, alpha: (x: Float, y: Float) -> Float): ImageBitmap {
    val source = asAndroidBitmap()
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val out = IntArray(width * height)
    for (row in 0 until height) {
        val from = if (upsideDown) height - 1 - row else row
        val y = row / (height - 1f).coerceAtLeast(1f)
        for (column in 0 until width) {
            val keep = alpha(column / (width - 1f).coerceAtLeast(1f), y).coerceIn(0f, 1f)
            val pixel = pixels[from * width + column]
            val a = ((pixel ushr ALPHA_SHIFT) * keep).roundToInt()
            out[row * width + column] = (a shl ALPHA_SHIFT) or (pixel and RGB)
        }
    }
    return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** The wash covers this much of the screen's height. */
private const val WASH_DEPTH = 0.62f
private const val POOL_X = 0.26f
private const val POOL_Y = 0.36f
private const val POOL_WIDTH = 0.95f
private const val POOL_HEIGHT = 0.7f
private const val WASH_DARK = 1f
private const val WASH_LIGHT = 0.9f
private const val SATURATION_DARK = 1.35f
private const val SATURATION_LIGHT = 1.4f
private const val ALPHA_SHIFT = 24
private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8
private const val BYTE = 0xFF
private const val RGB = 0x00FFFFFF
