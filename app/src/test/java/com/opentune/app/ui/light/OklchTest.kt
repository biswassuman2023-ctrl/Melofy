package com.opentune.app.ui.light

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OklchTest {

    @Test
    fun `known colours are read as their published values`() {
        val red = Oklch.from(Color.Red)
        assertEquals(0.628f, red.lightness, 0.001f)
        assertEquals(0.258f, red.chroma, 0.001f)
        assertEquals(29.23f, red.hue, 0.05f)

        val blue = Oklch.from(Color.Blue)
        assertEquals(0.452f, blue.lightness, 0.001f)
        assertEquals(264.05f, blue.hue, 0.05f)
    }

    @Test
    fun `white black and grey have no chroma`() {
        listOf(Color.White, Color.Black, Color(0xFF808080)).forEach { grey ->
            assertEquals(0f, Oklch.from(grey).chroma, 0.001f)
        }
        assertEquals(1f, Oklch.from(Color.White).lightness, 0.001f)
        assertEquals(0f, Oklch.from(Color.Black).lightness, 0.001f)
    }

    @Test
    fun `a colour survives being read and written`() {
        for (red in 0..255 step 51) for (green in 0..255 step 51) for (blue in 0..255 step 51) {
            val color = Color(red, green, blue)
            assertEquals(color.toArgb(), Oklch.from(color).toColor().toArgb())
        }
    }

    @Test
    fun `a colour no screen can show keeps its lightness and hue`() {
        for (hue in 0 until 360 step 10) {
            val shown = Oklch.from(Oklch(lightness = 0.7f, chroma = 0.4f, hue = hue.toFloat()).toColor())
            assertEquals(0.7f, shown.lightness, 0.01f)
            assertTrue(shown.chroma < 0.4f)
            val drift = abs(shown.hue - hue).let { minOf(it, 360 - it) }
            assertTrue("hue $hue became ${shown.hue}", drift < 2f)
        }
    }
}
