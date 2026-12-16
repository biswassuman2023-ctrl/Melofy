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
    fun `the cover is the width or 46 percent of the height, whichever is smaller`() {
        assertEquals(393.dp, playerMetrics(393.dp, 900.dp, 1f).side)
        assertEquals(851.dp * 0.46f, playerMetrics(393.dp, 851.dp, 1f).side)
        assertEquals(184.dp, playerMetrics(800.dp, 400.dp, 1f).side)
    }

    @Test
    fun `large text shrinks the cover and gives the title two lines`() {
        val large = playerMetrics(393.dp, 851.dp, 1.5f)
        assertEquals(851.dp * 0.38f, large.side)
        assertEquals(2, large.titleLines)
        assertEquals(1, playerMetrics(393.dp, 851.dp, 1.3f).titleLines)
    }

    @Test
    fun `short and narrow screens shrink the controls`() {
        val short = playerMetrics(393.dp, 600.dp, 1f)
        assertEquals(168.dp, short.glass.height)
        assertEquals(64.dp, short.glass.play)
        assertEquals(6.dp, short.titleGap)
        val narrow = playerMetrics(320.dp, 800.dp, 1f)
        assertEquals(64.dp, narrow.glass.play)
        assertEquals(48.dp, narrow.glass.skip)
        val usual = playerMetrics(393.dp, 851.dp, 1f)
        assertEquals(196.dp, usual.glass.height)
        assertEquals(76.dp, usual.glass.play)
        assertEquals(60.dp, usual.glass.skip)
    }

    @Test
    fun `turned on its side the cover takes 73 percent of the height`() {
        assertEquals(360.dp * 0.73f, landscapeCoverSide(780.dp, 360.dp, bottomBar = 0.dp))
    }

    @Test
    fun `the landscape cover leaves room below the line and beside it`() {
        // A navigation bar along the bottom takes from the cover, so the rod and the row still fit.
        assertEquals(360.dp - 48.dp - 92.dp, landscapeCoverSide(780.dp, 360.dp, bottomBar = 48.dp))
        // A nearly square window keeps the cover to 45% of the width.
        assertEquals(500.dp * 0.45f, landscapeCoverSide(500.dp, 480.dp, bottomBar = 0.dp))
        // Never smaller than 160.
        assertEquals(160.dp, landscapeCoverSide(800.dp, 200.dp, bottomBar = 48.dp))
    }
}
