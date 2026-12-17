package com.opentune.app.playback.sound

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SleepTimerTest {

    private var now = 100.minutes
    private val timer = SleepTimer { now }

    @Test
    fun `it counts down and never below zero`() {
        assertNull(timer.remaining())
        timer.start(30.minutes)
        now += 12.minutes
        assertEquals(18.minutes, timer.remaining())
        now += 60.minutes
        assertEquals(Duration.ZERO, timer.remaining())
    }

    @Test
    fun `a new choice takes the place of the old one`() {
        timer.start(30.minutes)
        timer.start(15.minutes)
        assertEquals(15.minutes, timer.remaining())
        timer.startAtEndOfSong()
        assertEquals(SleepAt.EndOfSong, timer.state.value)
        assertNull(timer.remaining())
        timer.cancel()
        assertNull(timer.state.value)
    }

    @Test
    fun `no time at all is refused`() {
        assertThrows(IllegalArgumentException::class.java) { timer.start(Duration.ZERO) }
    }
}
