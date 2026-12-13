package com.opentune.app.ui.components

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongLengthTest {

    @Test
    fun `a length reads as minutes and seconds`() {
        assertEquals("3:07", (3.minutes + 7.seconds).songLength())
        assertEquals("0:42", 42.seconds.songLength())
        assertEquals("12:00", 12.minutes.songLength())
    }

    @Test
    fun `past an hour the hours come first`() {
        assertEquals("1:02:45", (1.hours + 2.minutes + 45.seconds).songLength())
    }

    @Test
    fun `parts of a second are dropped, not rounded`() {
        assertEquals("3:07", (3.minutes + 7.seconds + 999.milliseconds).songLength())
    }

    @Test
    fun `an unknown or empty length shows nothing`() {
        assertNull((null as Duration?).songLength())
        assertNull(Duration.ZERO.songLength())
        assertNull((-5).seconds.songLength())
    }
}
