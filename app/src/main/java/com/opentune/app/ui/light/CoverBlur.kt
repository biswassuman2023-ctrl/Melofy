package com.opentune.app.ui.light

import kotlin.math.sqrt

/**
 * A cover after blurring. [brightest] and [darkest] are the greys, from 0 (black) to 1 (white), as
 * bright as its brightest and darkest pixels: a vivid blue is as bright as a rather dark grey.
 */
class BlurredCover(val pixels: IntArray, val brightest: Float, val darkest: Float)

/**
 * Blurs a square cover of [size] by [size] pixels until only its colours and where they lie are
 * left, and makes them a little stronger. Three box blurs come very close to a soft lens blur.
 */
fun blurCover(pixels: IntArray, size: Int): BlurredCover {
    require(pixels.size == size * size) { "${pixels.size} pixels aren't $size by $size" }
    val channels = listOf(RED, GREEN, BLUE).map { shift ->
        FloatArray(pixels.size) { (pixels[it] shr shift and 0xFF).toFloat() }
    }
    val radius = maxOf(1, size / RADIUS_PART)
    val spare = FloatArray(pixels.size)
    channels.forEach { channel ->
        repeat(PASSES) {
            blurLines(channel, spare, size, radius, along = 1, across = size)
            blurLines(spare, channel, size, radius, along = size, across = 1)
        }
    }
    return strengthened(channels)
}

/** Averages each pixel with its neighbours along one direction. The edges repeat themselves. */
private fun blurLines(from: FloatArray, to: FloatArray, size: Int, radius: Int, along: Int, across: Int) {
    val window = 2 * radius + 1
    for (line in 0 until size) {
        val start = line * across
        fun at(index: Int) = from[start + index.coerceIn(0, size - 1) * along]
        var sum = 0f
        for (index in -radius..radius) sum += at(index)
        for (index in 0 until size) {
            to[start + index * along] = sum / window
            sum += at(index + radius + 1) - at(index - radius)
        }
    }
}

private fun strengthened(channels: List<FloatArray>): BlurredCover {
    val (red, green, blue) = channels
    var brightest = 0f
    var darkest = 1f
    val pixels = IntArray(red.size) { index ->
        val grey = 0.2126f * red[index] + 0.7152f * green[index] + 0.0722f * blue[index]
        fun strong(value: Float) = (grey + (value - grey) * SATURATION + 0.5f).toInt().coerceIn(0, 255)
        val r = strong(red[index])
        val g = strong(green[index])
        val b = strong(blue[index])
        val light = greyAsBrightAs(r, g, b)
        brightest = maxOf(brightest, light)
        darkest = minOf(darkest, light)
        OPAQUE or (r shl RED) or (g shl GREEN) or (b shl BLUE)
    }
    return BlurredCover(pixels, brightest, darkest)
}

/** Screens show light on a curve; squaring undoes it closely enough to add up the three colours. */
private fun greyAsBrightAs(red: Int, green: Int, blue: Int): Float =
    sqrt((0.2126f * red * red + 0.7152f * green * green + 0.0722f * blue * blue)) / 255f

private const val RED = 16
private const val GREEN = 8
private const val BLUE = 0
private const val OPAQUE = 0xFF shl 24
private const val PASSES = 3
private const val RADIUS_PART = 20
private const val SATURATION = 1.3f
