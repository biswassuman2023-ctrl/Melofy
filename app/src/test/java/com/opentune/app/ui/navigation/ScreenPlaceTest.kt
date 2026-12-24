package com.opentune.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a screen travels to its place: whole, in time, and without a jump. */
class ScreenPlaceTest {
    private val frame = 16_666_667L

    @Test
    fun `a screen is seen where it begins, however long it took to build`() {
        val place = ScreenPlace(0f)
        place.moveTowards(1f, 5_000_000_000L)
        assertEquals(0f, place.shown, 0f)
        place.moveTowards(1f, 5_400_000_000L)
        assertTrue("a slow frame swallowed the movement: ${place.shown}", place.shown < 0.15f)
    }

    @Test
    fun `it goes one way, never past its place, and arrives within the time screens are kept`() {
        val place = ScreenPlace(0f)
        var before = 0f
        var frames = 0
        while (!place.isThere || frames == 0) {
            place.moveTowards(1f, 1L + frames * frame)
            assertTrue(place.shown in before..1f)
            before = place.shown
            frames++
            assertTrue("still moving after $frames frames", frames < 42)
        }
        assertEquals(1f, place.shown, 0f)
    }

    @Test
    fun `turned round half way it goes on from where it is`() {
        val place = ScreenPlace(0f)
        repeat(8) { place.moveTowards(1f, 1L + it * frame) }
        val there = place.shown
        place.moveTowards(0f, 1L + 8 * frame)
        assertTrue("jumped from $there to ${place.shown}", kotlin.math.abs(place.shown - there) < 0.12f)
        for (i in 9..60) place.moveTowards(0f, 1L + i * frame)
        assertEquals(0f, place.shown, 0f)
    }
}
