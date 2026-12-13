package com.opentune.app.ui.light

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Finds the one or two hues that stand for a cover. Colourful pixels count for more than dull ones,
 * and a colour that covers very little of the picture counts for little.
 */
fun pickCoverColours(pixels: IntArray): CoverColours {
    val wheel = HueWheel(pixels)
    val main = wheel.strongest { true }
    val second = wheel.strongest { bin -> hueGap(binCentre(bin), main.hue) >= SECOND_HUE_AWAY }
    return CoverColours(main.hue, main.chroma, second.hue, second.chroma)
}

/** A cover's colourful pixels, sorted into slices of the colour wheel. */
private class HueWheel(pixels: IntArray) {
    private val total = pixels.size
    private val count = IntArray(BINS)
    private val chroma = DoubleArray(BINS)
    private val chromaSquared = DoubleArray(BINS)
    private val x = DoubleArray(BINS)
    private val y = DoubleArray(BINS)

    init {
        pixels.forEach { add(Oklch.from(Color(it))) }
    }

    private fun add(pixel: Oklch) {
        if (pixel.chroma < DULL || pixel.lightness < NEARLY_BLACK) return
        val bin = (pixel.hue / BIN_DEGREES).toInt().coerceIn(0, BINS - 1)
        val angle = pixel.hue * PI / 180
        count[bin]++
        chroma[bin] += pixel.chroma.toDouble()
        chromaSquared[bin] += pixel.chroma.toDouble() * pixel.chroma
        x[bin] += pixel.chroma * cos(angle)
        y[bin] += pixel.chroma * sin(angle)
    }

    /** The most colourful stretch of the wheel, looking only at the slices [allowed]. */
    fun strongest(allowed: (Int) -> Boolean): HueAndChroma {
        val centre = (0 until BINS).maxBy { bin -> around(bin, allowed).sumOf { chroma[it] } }
        val bins = around(centre, allowed)
        val weight = bins.sumOf { chroma[it] }
        if (weight == 0.0) return HueAndChroma(hue = 0f, chroma = 0f)
        val hue = (atan2(bins.sumOf { y[it] }, bins.sumOf { x[it] }) * 180 / PI + 360) % 360
        val covered = bins.sumOf { count[it] }.toDouble() / total
        val strength = bins.sumOf { chromaSquared[it] } / weight * min(1.0, covered / ENOUGH_OF_COVER)
        return HueAndChroma(hue.toFloat(), strength.toFloat())
    }

    private fun around(bin: Int, allowed: (Int) -> Boolean) =
        (-SPREAD..SPREAD).map { (bin + it + BINS) % BINS }.filter(allowed)
}

private class HueAndChroma(val hue: Float, val chroma: Float)

private fun binCentre(bin: Int) = (bin + 0.5f) * BIN_DEGREES

private fun hueGap(a: Float, b: Float) = abs(a - b).let { min(it, 360f - it) }

private const val BINS = 36
private const val BIN_DEGREES = 360f / BINS
private const val SPREAD = 2
private const val SECOND_HUE_AWAY = 30f
private const val DULL = 0.02f
private const val NEARLY_BLACK = 0.08f

/** A colour filling this much of the cover counts fully; a smaller patch counts for less. */
private const val ENOUGH_OF_COVER = 0.1
