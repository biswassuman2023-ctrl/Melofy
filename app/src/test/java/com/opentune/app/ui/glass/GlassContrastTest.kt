package com.opentune.app.ui.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import com.opentune.app.ui.shell.quietTab
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.TEXT_CONTRAST
import com.opentune.app.ui.theme.assertContrast
import com.opentune.app.ui.theme.forEveryLook
import org.junit.Test

/** Text on panels, with the brightest or darkest thing there can be behind them. */
class GlassContrastTest {

    @Test
    fun `text is readable on frosted glass`() = forEveryLook { look, colors ->
        val behind = if (colors.isDark) BrightestBehindFrost else Color.Black
        everyHeight { height ->
            val panel = panel(GlassLook.LIVE, colors, behind, height)
            val glow = FROST_GLOW * (1f - height / GLOW_REACH).coerceAtLeast(0f)
            assertReadable(colors, white(glow).compositeOver(panel), "frost at $height, $look")
        }
    }

    @Test
    fun `text is readable on tinted and solid panels`() = forEveryLook { look, colors ->
        val behind = if (colors.isDark) Color.White else Color.Black
        everyHeight { height ->
            assertReadable(colors, panel(GlassLook.TINTED, colors, behind, height), "tint at $height, $look")
            assertReadable(colors, panel(GlassLook.SOLID, colors, behind, height), "solid at $height, $look")
        }
    }

    @Test
    fun `text and the tabs are readable on smoked glass`() = forEveryLook { look, colors ->
        val behind = if (colors.isDark) BrightestBehindFrost else Color.Black
        everyHeight { height ->
            val panel = panel(GlassLook.LIVE, colors, behind, height, GlassKind.SMOKE)
            assertReadable(colors, panel, "smoke at $height, $look")
            assertContrast(TEXT_CONTRAST, colors.text.copy(alpha = quietTab(colors.isDark)), panel, "a tab at $height, $look")
        }
    }

    private fun panel(look: GlassLook, colors: OpenTuneColors, behind: Color, height: Float, kind: GlassKind = GlassKind.FROST): Color =
        washes(kind, look, colors).fold(behind) { below, wash -> wash.at(height).compositeOver(below) }

    private fun assertReadable(colors: OpenTuneColors, background: Color, where: String) {
        assertContrast(TEXT_CONTRAST, colors.text, background, where)
        assertContrast(TEXT_CONTRAST, colors.textSecondary, background, "secondary, $where")
    }

    /** From where the first line of text on a panel can be, to the bottom. */
    private fun everyHeight(check: (Float) -> Unit) = (3..20).forEach { check(it / 20f) }

    private fun Wash.at(position: Float): Color {
        val next = stops.indexOfFirst { it.first >= position }.coerceAtLeast(1)
        val (fromAt, from) = stops[next - 1]
        val (toAt, to) = stops[next]
        return lerp(from, to, ((position - fromAt) / (toAt - fromAt)).coerceIn(0f, 1f))
    }
}
