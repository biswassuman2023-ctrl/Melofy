package com.opentune.app.playback.source

import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongUriTest {

    private fun ref(provider: String, id: String) = ProviderRef(ProviderId(provider), id)

    @Test
    fun `round trips song id and refs in order`() {
        val uri = SongUri(SongId("3f2b-uuid"), listOf(ref("youtube", "dQw4w9WgXcQ"), ref("audius", "42")))

        val text = uri.toUriString()

        assertEquals("opentune://song/3f2b-uuid?ref=youtube/dQw4w9WgXcQ&ref=audius/42", text)
        assertEquals(uri, SongUri.parse(text))
    }

    @Test
    fun `round trips ids with reserved and non-ASCII characters`() {
        val external = "a/b?c=d&e+f g%20#h ü 音"
        val uri = SongUri(SongId("id with/slash&?"), listOf(ref("internet-archive", external)))

        val text = uri.toUriString()
        val parsed = SongUri.parse(text)

        assertTrue("only one '?' expected in $text", text.count { it == '?' } == 1)
        assertEquals(uri, parsed)
        assertEquals(external, parsed?.refs?.single()?.externalId)
    }

    @Test
    fun `parse rejects malformed uris`() {
        listOf(
            "",
            "https://example.com/a.mp3",
            "opentune://song/",
            "opentune://song/id",
            "opentune://song/id?",
            "opentune://song/id?ref=",
            "opentune://song/id?ref=youtube",
            "opentune://song/id?ref=youtube/",
            "opentune://song/id?ref=/abc",
            "opentune://song/id?ref=Bad_Provider/abc",
            "opentune://song/id?other=youtube/abc",
            "opentune://song/id?ref=youtube/abc&",
            "opentune://song/a/b?ref=youtube/abc",
            "opentune://song/%20?ref=youtube/abc",
            "opentune://song/id?ref=youtube/%20",
            "opentune://song/id?ref=youtube/%zz",
        ).forEach { assertNull("expected null for '$it'", SongUri.parse(it)) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `requires at least one ref`() {
        SongUri(SongId("id"), emptyList())
    }
}
