package com.opentune.app.ui.feature.home

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturedCardSizeTest {

    @Test
    fun `upright, a card is the room across less the peek and a little taller than wide`() {
        val size = featuredCardSize(across = 411.dp, windowHeight = 914.dp, room = 700.dp)
        assertEquals(339f, size.width.value, 0.5f)
        assertEquals(339f * 1.12f, size.height.value, 0.5f)
    }

    @Test
    fun `upright on a large screen the height stops at 400`() {
        assertEquals(400f, featuredCardSize(800.dp, 1200.dp, 1000.dp).height.value, 0.01f)
    }

    @Test
    fun `turned, a card fits whole in the room between the greeting and the dock`() {
        val size = featuredCardSize(across = 760.dp, windowHeight = 393.dp, room = 150.dp)
        assertEquals(150f, size.height.value, 0.01f)
        assertEquals(360f, size.width.value, 0.01f)
        assertTrue("wider than tall: $size", size.width > size.height)
    }

    @Test
    fun `turned, a card never shrinks below what its words and Play need`() {
        assertEquals(112f, featuredCardSize(700.dp, 320.dp, 80.dp).height.value, 0.01f)
        assertEquals(224f, featuredCardSize(700.dp, 320.dp, 80.dp, fontScale = 2f).height.value, 0.01f)
        assertEquals(300f, featuredCardSize(1200.dp, 800.dp, 600.dp).height.value, 0.01f)
    }
}
