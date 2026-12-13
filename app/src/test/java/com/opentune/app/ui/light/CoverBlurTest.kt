package com.opentune.app.ui.light

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverBlurTest {

    @Test
    fun `a flat grey cover comes out the same, edges included`() {
        val blurred = blurCover(IntArray(SIZE * SIZE) { GREY }, SIZE)
        assertTrue(blurred.pixels.all { it == GREY })
        assertEquals(0x80 / 255f, blurred.brightest, 0.001f)
        assertEquals(0x80 / 255f, blurred.darkest, 0.001f)
    }

    @Test
    fun `a hard edge becomes a smooth one`() {
        val blurred = blurCover(IntArray(SIZE * SIZE) { if (it % SIZE < SIZE / 2) BLACK else WHITE }, SIZE)
        val row = (0 until SIZE).map { blurred.pixels[SIZE * SIZE / 2 + it] and 0xFF }
        assertTrue("brighter from left to right", row.zipWithNext().all { (a, b) -> b >= a })
        assertTrue("no step is hard", row.zipWithNext().all { (a, b) -> abs(b - a) < 20 })
        assertTrue("black and white survive far from the edge", row.first() < 5 && row.last() > 250)
    }

    @Test
    fun `colours stay where they were`() {
        // Blue above, orange below, as a picture that isn't the same on its side would show.
        val blurred = blurCover(IntArray(SIZE * SIZE) { if (it < SIZE * SIZE / 2) BLUE else ORANGE }, SIZE)
        assertTrue(blurred.pixels.first().let { it and 0xFF > 200 && (it shr 16 and 0xFF) < 50 })
        assertTrue(blurred.pixels.last().let { it and 0xFF < 50 && (it shr 16 and 0xFF) > 200 })
    }

    @Test
    fun `colour gets stronger and grey stays grey`() {
        val dull = 0xFF806060.toInt()
        val pixel = blurCover(IntArray(SIZE * SIZE) { dull }, SIZE).pixels[0]
        assertTrue((pixel shr 16 and 0xFF) - (pixel and 0xFF) > 0x20)
    }

    @Test
    fun `a vivid colour counts as darker than white`() {
        val blurred = blurCover(IntArray(SIZE * SIZE) { BLUE }, SIZE)
        assertTrue("${blurred.brightest}", blurred.brightest < 0.4f)
    }

    @Test
    fun `the picture must be square`() {
        assertThrows(IllegalArgumentException::class.java) { blurCover(IntArray(10), SIZE) }
    }

    private companion object {
        const val SIZE = 160
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val GREY = 0xFF808080.toInt()
        const val BLUE = 0xFF1010E0.toInt()
        const val ORANGE = 0xFFE08010.toInt()
    }
}
