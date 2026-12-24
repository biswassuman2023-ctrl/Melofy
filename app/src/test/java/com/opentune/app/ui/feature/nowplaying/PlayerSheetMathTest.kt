package com.opentune.app.ui.feature.nowplaying

import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSheetMathTest {

    @Test
    fun `let go slowly, the player goes where it is nearer`() {
        assertTrue(settlesOpen(0.6f, 0f))
        assertFalse(settlesOpen(0.4f, 0f))
    }

    @Test
    fun `a flick decides by its direction, wherever it is let go`() {
        assertTrue(settlesOpen(0.1f, 2f))
        assertFalse(settlesOpen(0.9f, -2f))
    }

    @Test
    fun `a slower throw coasts on before it is judged`() {
        assertTrue(settlesOpen(0.4f, 0.8f))
        assertFalse(settlesOpen(0.6f, -0.8f))
    }

    @Test
    fun `the rod holds the finger's place until playback is within a second and a half`() {
        val length = 4.minutes
        val target = 0.5f
        assertFalse(caughtUp(0.4f, target, length))
        assertTrue(caughtUp(target + (1.seconds / length).toFloat(), target, length))
        assertFalse(caughtUp(target + (2.seconds / length).toFloat(), target, length))
    }

    @Test
    fun `the cover runs the full width, as tall as it is wide but at most half the height`() {
        assertEquals(393.dp, playerMetrics(393.dp, 900.dp, 1f).coverHeight)
        assertEquals(700.dp * 0.5f, playerMetrics(393.dp, 700.dp, 1f).coverHeight)
    }

    @Test
    fun `large text shortens the cover and gives the title two lines`() {
        val large = playerMetrics(393.dp, 851.dp, 1.5f)
        assertEquals(851.dp * 0.4f, large.coverHeight)
        assertEquals(2, large.titleLines)
        assertEquals(1, playerMetrics(393.dp, 851.dp, 1.3f).titleLines)
    }

    @Test
    fun `short and narrow screens get the smaller transport`() {
        assertEquals(TransportSizes.Compact, playerMetrics(393.dp, 650.dp, 1f).transport)
        assertEquals(TransportSizes.Compact, playerMetrics(320.dp, 800.dp, 1f).transport)
        assertEquals(TransportSizes.Full, playerMetrics(393.dp, 851.dp, 1f).transport)
    }

    @Test
    fun `turned on its side the cover is as tall as the window`() {
        assertEquals(360.dp, landscapeCoverSide(851.dp, 360.dp))
    }

    @Test
    fun `a nearly square window keeps the cover to 46 percent of its width`() {
        assertEquals(500.dp * 0.46f, landscapeCoverSide(500.dp, 480.dp))
    }

    @Test
    fun `the time left is shown with a minus and never below nothing`() {
        assertEquals("-3:12", remaining(1.seconds, 193.seconds))
        assertEquals("-0:00", remaining(200.seconds, 193.seconds))
    }
}
