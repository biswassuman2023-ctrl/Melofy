package com.opentune.app.ui.light

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import com.opentune.app.ui.theme.OpenTuneColors

/**
 * How a cover's blurred picture is changed before it is drawn: made [saturation] times as colourful
 * and, only if the cover is very bright (or, in the light theme, very dark), moved just far enough
 * that text on it can be read. Colour and contrast within the picture stay.
 */
internal fun ambientTone(
    brightest: Float,
    darkest: Float,
    isDark: Boolean,
    saturation: Float = 1f,
): ColorMatrix {
    val matrix = ColorMatrix()
    if (isDark) {
        val dim = BRIGHTEST_IN_DARK / maxOf(brightest, BRIGHTEST_IN_DARK)
        matrix.setToScale(dim, dim, dim, 1f)
    } else {
        val lift = (1f - DARKEST_IN_LIGHT) / maxOf(1f - darkest, 1f - DARKEST_IN_LIGHT)
        matrix.setToScale(lift, lift, lift, 1f)
        for (row in 0..2) matrix[row, OFFSET] = (1f - lift) * 255f
    }
    if (saturation != 1f) matrix *= ColorMatrix().apply { setToSaturation(saturation) }
    return matrix
}

internal fun ColorMatrix.asFilter() = ColorFilter.colorMatrix(this)

/** The theme's own colour over the light behind a whole screen, from top to bottom. */
internal fun ambientVeil(colors: OpenTuneColors): List<Pair<Float, Color>> =
    if (colors.isDark) {
        listOf(0f to colors.field.copy(alpha = 0.50f), 0.85f to colors.fieldDeep.copy(alpha = 0.76f))
    } else {
        listOf(0f to colors.field.copy(alpha = 0.58f), 0.85f to colors.fieldDeep.copy(alpha = 0.90f))
    }

/** No part of a cover's light is drawn stronger than this in the dark theme... */
internal const val BRIGHTEST_IN_DARK = 0.60f

/** ...or weaker than this in the light one. */
internal const val DARKEST_IN_LIGHT = 0.30f

private const val OFFSET = 4
