package com.opentune.app.ui.light

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.feature.lyrics.lyricWaiting
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.TEXT_CONTRAST
import com.opentune.app.ui.theme.assertContrast
import com.opentune.app.ui.theme.forEveryLook
import org.junit.Assert.assertEquals
import org.junit.Test

/** Text over a cover's light, for the brightest and darkest covers there can be. */
class AmbientContrastTest {

    @Test
    fun `text is readable over the light behind a screen`() = forEveryLook { look, colors ->
        ambientVeil(colors).forEach { (_, veil) -> assertReadable(colors, veil.compositeOver(worst(colors)), look) }
    }

    @Test
    fun `lyrics not being sung are readable over that light too`() = forEveryLook { look, colors ->
        ambientVeil(colors).forEach { (_, veil) ->
            val background = veil.compositeOver(worst(colors))
            assertContrast(TEXT_CONTRAST, colors.lyricWaiting().compositeOver(background), background, "waiting, $look")
        }
    }

    @Test
    fun `text is readable over the water from where the title starts`() = forEveryLook { look, colors ->
        val water = waterVeils(colors).first()
        water.filter { (at, _) -> at >= 18.dp }.forEach { (at, veil) ->
            assertReadable(colors, veil.compositeOver(worst(colors)), "$at below the line, $look")
        }
    }

    @Test
    fun `covers are dimmed or lifted only as far as needed`() {
        assertEquals(0.6f, shown(1f, isDark = true, brightest = 1f, darkest = 0f), NEAR)
        assertEquals(0.5f, shown(0.5f, isDark = true, brightest = 0.5f, darkest = 0f), NEAR)
        assertEquals(0.3f, shown(0f, isDark = false, brightest = 1f, darkest = 0f), NEAR)
        assertEquals(1f, shown(1f, isDark = false, brightest = 1f, darkest = 0f), NEAR)
        assertEquals(0.4f, shown(0.4f, isDark = false, brightest = 1f, darkest = 0.4f), NEAR)
    }

    private fun assertReadable(colors: OpenTuneColors, background: Color, where: String) {
        assertContrast(TEXT_CONTRAST, colors.text, background, where)
        assertContrast(TEXT_CONTRAST, colors.textSecondary, background, "secondary, $where")
    }

    private fun worst(colors: OpenTuneColors): Color = (if (colors.isDark) BRIGHTEST_IN_DARK else DARKEST_IN_LIGHT).let { Color(it, it, it) }

    /** What a grey of [value] in the picture becomes. */
    private fun shown(value: Float, isDark: Boolean, brightest: Float, darkest: Float): Float {
        val tone: ColorMatrix = ambientTone(brightest, darkest, isDark)
        return tone[0, 0] * value + tone[0, 4] / 255f
    }

    private companion object {
        const val NEAR = 0.001f
    }
}
