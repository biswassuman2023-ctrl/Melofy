package com.opentune.app.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseFeedTest {

    @Test
    fun `versions are compared by their numbers`() {
        assertTrue(isNewer("1.1", "1.0"))
        assertTrue(isNewer("1.10", "1.9"))
        assertTrue(isNewer("2", "1.9.9"))
        assertTrue(isNewer("1.0.1", "1.0"))
        assertFalse(isNewer("1.0", "1.0"))
        assertFalse(isNewer("1.0.0", "1.0"))
        assertFalse(isNewer("0.9", "1.0"))
        listOf("", "1.x", "1.2-beta", "-1", "1..2", "../1", "99999999999").forEach { assertFalse(it, isNewer(it, "0")) }
    }

    @Test
    fun `a release gives its app file, size and checksum`() {
        val found = release().newerThan("1.0")!!
        assertEquals("1.1", found.version)
        assertEquals(7L, found.size)
        assertEquals("abc", found.sha256)
    }

    @Test
    fun `what isn't a newer public release with an app from Melofy's page is no update`() {
        assertNull(release().newerThan("1.1"))
        assertNull(release().copy(draft = true).newerThan("1.0"))
        assertNull(release().copy(prerelease = true).newerThan("1.0"))
        assertNull(release().copy(assets = emptyList()).newerThan("1.0"))
        assertNull(release(url = "https://example.com/Melofy-1.1.apk").newerThan("1.0"))
        assertNull(release(url = "http://github.com/biswassuman2023-ctrl/Melofy/releases/download/v1.1/Melofy-1.1.apk").newerThan("1.0"))
        assertNull(release(size = 0).newerThan("1.0"))
        assertNull(release(size = 1L shl 40).newerThan("1.0"))
    }

    @Test
    fun `the notes are the points under what's new, without Markdown`() {
        val body = "**Melofy**\r\n- not this\r\n\r\n## What's new\r\n\r\n- **Faster** search with `less` data\r\n* See [the page](https://x.y)\r\n\r\n## Install\r\n- nor this"
        assertEquals(listOf("Faster search with less data", "See the page"), notesOf(body))
        assertEquals(listOf("one"), notesOf("words\n- one"))
        assertEquals(emptyList<String>(), notesOf(""))
        val long = notesOf((1..20).joinToString("\n") { "- " + "a".repeat(500) })
        assertEquals(6, long.size)
        assertTrue(long.all { it.length <= 161 })
    }

    private fun release(url: String = ReleaseFeed.FILES + "v1.1/Melofy-1.1.apk", size: Long = 7) = GitHubRelease(
        "v1.1",
        assets = listOf(GitHubFile("Melofy-1.1.apk.sha256", 3, ReleaseFeed.FILES + "v1.1/x"), GitHubFile("Melofy-1.1.apk", size, url, "sha256:ABC")),
    )
}
