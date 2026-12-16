package com.opentune.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UserPlaylistTest {

    @Test
    fun `a name is trimmed, and can't be empty or too long`() {
        assertEquals("Late nights", UserPlaylist.validName("  Late nights \n"))
        assertNull(UserPlaylist.validName(" \t "))
        assertEquals(100, UserPlaylist.validName("x".repeat(100))?.length)
        assertNull(UserPlaylist.validName("x".repeat(101)))
    }

    @Test
    fun `the limit counts characters, not halves of them`() {
        val notes = String(Character.toChars(0x1F3B5)).repeat(100)
        assertEquals(notes, UserPlaylist.validName(notes))
    }
}
