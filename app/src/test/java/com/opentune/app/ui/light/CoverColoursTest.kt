package com.opentune.app.ui.light

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverColoursTest {

    @Test
    fun `a nearly grey cover gives no colour`() {
        assertEquals(0f, CoverColours(hue = 45f, chroma = 0.029f).strength)
        assertEquals(0.03f, CoverColours(hue = 45f, chroma = 0.03f).strength)
    }

    @Test
    fun `a second colour far enough from the first is used for the rim`() {
        assertEquals(60f, CoverColours(hue = 20f, chroma = 0.1f, secondHue = 60f, secondChroma = 0.1f).rimHue)
        assertEquals(340f, CoverColours(hue = 20f, chroma = 0.1f, secondHue = 340f, secondChroma = 0.1f).rimHue)
    }

    @Test
    fun `a second colour too close or too grey is ignored`() {
        assertEquals(10f, CoverColours(hue = 10f, chroma = 0.1f, secondHue = 345f, secondChroma = 0.1f).rimHue)
        assertEquals(10f, CoverColours(hue = 10f, chroma = 0.1f, secondHue = 200f, secondChroma = 0.02f).rimHue)
    }
}
