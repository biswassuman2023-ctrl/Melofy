package com.opentune.app.ui.light

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverColourPickerTest {

    @Test
    fun `a cover of one colour gives its hue`() {
        val red = pickCoverColours(cover(RED to 100))
        assertHue(29f, red.hue)
        assertTrue("${red.chroma}", red.chroma > 0.2f)
        assertEquals("no second colour", 0f, red.secondChroma)
    }

    @Test
    fun `the colour covering most of the cover leads and the next one follows`() {
        val colours = pickCoverColours(cover(BLUE to 70, ORANGE to 30))
        assertHue(264f, colours.hue)
        assertHue(58f, colours.rimHue)
    }

    @Test
    fun `black, white and grey covers give no colour`() {
        listOf(cover(BLACK to 100), cover(WHITE to 100), cover(GREY to 60, WHITE to 40)).forEach {
            assertEquals(0f, pickCoverColours(it).strength)
        }
    }

    @Test
    fun `a little colour on a grey cover tints the app only a little`() {
        val colours = pickCoverColours(cover(GREY to 96, RED to 4))
        assertHue(29f, colours.hue)
        assertTrue("${colours.chroma}", colours.chroma in 0.03f..0.12f)
    }

    @Test
    fun `a speck of colour is ignored`() {
        assertEquals(0f, pickCoverColours(cover(GREY to 995, RED to 5)).strength)
    }

    @Test
    fun `shades of one colour don't count as two`() {
        val colours = pickCoverColours(cover(0xFFB03020.toInt() to 50, 0xFFC84830.toInt() to 50))
        assertEquals("the rim uses the main hue", colours.hue, colours.rimHue)
    }

    @Test
    fun `hues either side of zero belong together`() {
        val colours = pickCoverColours(cover(0xFFE0207A.toInt() to 50, 0xFFE02060.toInt() to 50))
        assertTrue("${colours.hue}", colours.hue < 20f || colours.hue > 350f)
    }

    @Test
    fun `an empty picture gives no colour`() = assertEquals(0f, pickCoverColours(IntArray(0)).strength)

    private fun cover(vararg parts: Pair<Int, Int>): IntArray =
        parts.flatMap { (color, count) -> List(count * 10) { color } }.toIntArray()

    private fun assertHue(expected: Float, actual: Float) = assertEquals(expected, actual, 8f)

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val GREY = 0xFF808080.toInt()
        const val RED = 0xFFFF0000.toInt()
        const val BLUE = 0xFF0000FF.toInt()
        const val ORANGE = 0xFFFF8800.toInt()
    }
}
