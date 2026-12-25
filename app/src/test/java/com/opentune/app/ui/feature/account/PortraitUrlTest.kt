package com.opentune.app.ui.feature.account

import org.junit.Assert.assertEquals
import org.junit.Test

class PortraitUrlTest {

    @Test
    fun `Google's small picture is asked for larger`() {
        assertEquals("https://lh3.googleusercontent.com/a/abc=s384-c", largePortraitUrl("https://lh3.googleusercontent.com/a/abc=s96-c"))
    }

    @Test
    fun `any other address stays as it is`() {
        listOf(
            "https://lh3.googleusercontent.com/a/abc",
            "https://pictures.test/a=s96-c",
            "https://pictures.test/lh3.googleusercontent.com/a=s96-c",
        ).forEach { assertEquals(it, largePortraitUrl(it)) }
    }
}
