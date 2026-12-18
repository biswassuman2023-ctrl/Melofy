package com.opentune.app.ui.feature.search

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt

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

private const val ALPHA_SHIFT = 24
private const val RGB = 0x00FFFFFF
