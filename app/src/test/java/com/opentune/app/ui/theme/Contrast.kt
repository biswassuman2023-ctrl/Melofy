package com.opentune.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.opentune.app.ui.light.CoverColours
import org.junit.Assert.assertTrue

/** What text, and everything else that must be seen, needs. */
const val TEXT_CONTRAST = 4.5f
const val GRAPHIC_CONTRAST = 3f

/** Every hue at several strengths, and no cover at all, in both themes. */
fun forEveryLook(check: (look: String, colors: OpenTuneColors) -> Unit) {
    listOf(true, false).forEach { dark ->
        check("dark=$dark, no cover", openTuneColors(dark))
        for (hue in 0 until 360) for (chroma in listOf(0f, 0.03f, 0.06f, 0.11f, 0.2f, 0.35f)) {
            val cover = CoverColours(hue = hue.toFloat(), chroma = chroma)
            check("dark=$dark, hue $hue, chroma $chroma", openTuneColors(dark, cover))
        }
    }
}

fun assertContrast(atLeast: Float, color: Color, background: Color, what: String) {
    val a = color.compositeOver(background).luminance() + 0.05f
    val b = background.luminance() + 0.05f
    val contrast = maxOf(a, b) / minOf(a, b)
    assertTrue("$what: $contrast, needs $atLeast", contrast >= atLeast)
}
