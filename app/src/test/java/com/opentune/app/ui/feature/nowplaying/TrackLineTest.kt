package com.opentune.app.ui.feature.nowplaying

import kotlin.math.abs
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackLineTest {

    private val heights = (0..STEPS).map { trackWave(it / STEPS.toFloat()) }

    @Test
    fun `the curve stays within its room and is level at both ends`() {
        assertTrue(heights.all { it in -1f..1f })
        assertEquals(0f, heights.first(), 0f)
        assertEquals(0f, heights.last(), 0f)
    }

    @Test
    fun `it really rises and dips, but only a few times`() {
        assertTrue("highest ${heights.max()}", heights.max() > 0.5f)
        assertTrue("lowest ${heights.min()}", heights.min() < -0.5f)
        val turns = heights.zipWithNext { a, b -> b - a }.filter { it != 0f }.zipWithNext().count { (a, b) -> a * b < 0 }
        assertTrue("$turns turns", turns in 2..5)
    }

    @Test
    fun `it has no corners or jumps`() {
        val steps = heights.zipWithNext { a, b -> b - a }
        assertTrue(steps.all { abs(it) < 0.02f })
        assertTrue(steps.zipWithNext { a, b -> abs(b - a) }.all { it < 0.001f })
    }

    @Test
    fun `places outside the song are its ends`() {
        assertEquals(trackWave(0f), trackWave(-3f), 0f)
        assertEquals(trackWave(1f), trackWave(7f), 0f)
    }

    @Test
    fun `the dot is drawn as often as it moves, within reason`() {
        assertEquals(120L, redrawMillis(4.minutes))
        assertEquals(16L, redrawMillis(5.seconds))
        assertEquals(200L, redrawMillis(90.minutes))
        assertEquals(16L, redrawMillis(null))
    }

    private companion object {
        const val STEPS = 1_000
    }
}
