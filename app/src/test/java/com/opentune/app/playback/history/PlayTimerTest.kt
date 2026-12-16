package com.opentune.app.playback.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayTimerTest {

    private val timer = PlayTimer()

    @Test
    fun `a long song counts after thirty seconds, once`() {
        timer.newSong(0, lengthMs = 240_000, playing = true)
        assertFalse(timer.counts(29_999))
        assertEquals(1L, timer.remaining(29_999))
        assertTrue(timer.counts(30_000))
        assertFalse(timer.counts(60_000))
        assertNull(timer.remaining(60_000))
    }

    @Test
    fun `a short song counts after half of it`() {
        timer.newSong(0, lengthMs = 20_000, playing = true)
        assertFalse(timer.counts(9_999))
        assertTrue(timer.counts(10_000))
    }

    @Test
    fun `an unknown length needs thirty seconds, until the length is learnt`() {
        timer.newSong(0, lengthMs = null, playing = true)
        assertFalse(timer.counts(20_000))
        assertEquals(10_000L, timer.remaining(20_000))
        timer.length(null)
        assertFalse(timer.counts(20_000))
        timer.length(40_000)
        assertTrue(timer.counts(20_000))
    }

    @Test
    fun `pauses and buffering add nothing`() {
        timer.newSong(0, lengthMs = 240_000, playing = false)
        assertFalse(timer.counts(100_000))
        timer.playing(100_000, true)
        timer.playing(120_000, false)
        assertFalse(timer.counts(900_000))
        assertNull(timer.remaining(900_000))
        timer.playing(900_000, true)
        assertEquals(10_000L, timer.remaining(900_000))
        assertTrue(timer.counts(910_000))
    }

    @Test
    fun `another song, or the same one again, starts from nothing`() {
        timer.newSong(0, lengthMs = 240_000, playing = true)
        timer.newSong(25_000, lengthMs = 240_000, playing = true)
        assertFalse(timer.counts(50_000))
        assertTrue(timer.counts(55_000))
        timer.newSong(240_000, lengthMs = 240_000, playing = true)
        assertFalse(timer.counts(250_000))
        assertTrue(timer.counts(270_000))
    }
}
