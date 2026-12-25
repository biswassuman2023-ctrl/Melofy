package com.opentune.app.ui.components

import androidx.compose.ui.graphics.Color
import com.opentune.app.ui.light.Oklch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RibbonTest {

    @Test
    fun `the first colour is Melofy's own pink and the presses lead back to it`() {
        assertEquals(Color(0xFFFF87C3), RibbonDye.All.first().main)
        val round = generateSequence(0, RibbonDye::after).take(RibbonDye.All.size + 1).toList()
        assertEquals(listOf(0, 1, 2, 3, 0), round)
    }

    @Test
    fun `every colour is as light as the pink`() {
        val pink = Oklch.from(RibbonDye.All.first().main).lightness
        RibbonDye.All.forEach { assertEquals(pink, Oklch.from(it.main).lightness, 0.01f) }
    }

    @Test
    fun `the drop only ever runs on, and its tail leaves the end`() {
        val places = (0..RibbonTiming.WHOLE step 10).map { RibbonTiming.head(it.toFloat(), END) }
        assertTrue(places.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(0f, places.first(), 0.01f)
        assertEquals(END + RibbonTiming.TAIL, places.last(), 0.01f)
        assertEquals(300f, RibbonTiming.head(RibbonTiming.passes(300f, END), END), 1f)
    }

    @Test
    fun `a letter lifts once and stands still when the drop is done`() {
        assertEquals(0f, RibbonTiming.lift(-5f), 0f)
        val heights = (0..1_000).map { RibbonTiming.lift(it.toFloat()) }
        assertEquals(1f, heights.max(), 0.06f)
        assertTrue(heights.min() > -0.3f)
        // The last letter is nudged late: what is left when the drop is dropped can't be seen.
        assertTrue(kotlin.math.abs(RibbonTiming.lift(RibbonTiming.WHOLE - RibbonTiming.passes(END, END))) < 0.05f)
    }

    private companion object {
        const val END = 645f
    }
}
