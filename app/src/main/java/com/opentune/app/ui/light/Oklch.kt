package com.opentune.app.ui.light

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * A colour as lightness (0 to 1), chroma (0 is grey) and hue in degrees, in the OKLCH space, where
 * equal steps look equal. Melofy's colours are defined in it so a cover's hue never changes how
 * readable the text is.
 */
data class Oklch(val lightness: Float, val chroma: Float, val hue: Float) {

    /** The nearest colour a screen can show: chroma is reduced until it fits, lightness and hue stay. */
    fun toColor(): Color {
        linearRgb(chroma)?.let { return it.toColor() }
        var fits = 0f
        var tooMuch = chroma
        repeat(GAMUT_STEPS) {
            val middle = (fits + tooMuch) / 2
            if (linearRgb(middle) != null) fits = middle else tooMuch = middle
        }
        return (linearRgb(fits) ?: grey()).toColor()
    }

    /** Linear red, green and blue, or null when the colour is outside what sRGB can show. */
    private fun linearRgb(chroma: Float): DoubleArray? {
        val angle = hue * PI / 180
        val a = chroma * cos(angle)
        val b = chroma * sin(angle)
        val l = (lightness + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val m = (lightness - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val s = (lightness - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        val rgb = doubleArrayOf(
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
        )
        return rgb.takeIf { channels -> channels.all { it in -TOLERANCE..1 + TOLERANCE } }
    }

    /** Only for a lightness outside 0 to 1, which no screen can show. */
    private fun grey(): DoubleArray {
        val value = lightness.coerceIn(0f, 1f).toDouble().pow(3)
        return doubleArrayOf(value, value, value)
    }

    private fun DoubleArray.toColor() = Color(encode(this[0]), encode(this[1]), encode(this[2]))

    private fun encode(linear: Double): Float {
        val value = if (linear <= 0.0031308) linear * 12.92 else 1.055 * linear.pow(1 / 2.4) - 0.055
        return value.coerceIn(0.0, 1.0).toFloat()
    }

    companion object {
        private const val GAMUT_STEPS = 12
        private const val TOLERANCE = 0.0005

        /** Reads an opaque sRGB colour. Greys get hue 0. */
        fun from(color: Color): Oklch {
            val r = decode(color.red)
            val g = decode(color.green)
            val b = decode(color.blue)
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            val lightness = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
            val labA = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
            val labB = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
            val chroma = hypot(labA, labB)
            val hue = if (chroma < 1e-4) 0.0 else (atan2(labB, labA) * 180 / PI + 360) % 360
            return Oklch(lightness.toFloat(), chroma.toFloat(), hue.toFloat())
        }

        private fun decode(channel: Float): Double =
            if (channel <= 0.04045f) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
    }
}
