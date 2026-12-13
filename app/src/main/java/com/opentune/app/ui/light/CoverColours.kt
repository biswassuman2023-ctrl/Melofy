package com.opentune.app.ui.light

import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.math.min

/**
 * The colour a song's cover gives the app: its main hue and, when the cover has one, a second hue.
 * Hues are degrees from 0 to 360; chroma 0 is grey.
 */
@Immutable
data class CoverColours(
    val hue: Float,
    val chroma: Float,
    val secondHue: Float = hue,
    val secondChroma: Float = 0f,
) {
    /** How colourful the app may get. A nearly grey cover gives no colour at all. */
    val strength: Float get() = if (chroma < GREY_BELOW) 0f else chroma

    /** The hue of the glass's second rim: a real second colour of the cover, or the main one. */
    val rimHue: Float
        get() = if (secondChroma < GREY_BELOW || hueGap < DISTINCT_HUES) hue else secondHue

    private val hueGap: Float get() = abs(hue - secondHue).let { min(it, 360f - it) }

    private companion object {
        const val GREY_BELOW = 0.03f
        const val DISTINCT_HUES = 30f
    }
}
