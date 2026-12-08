package com.opentune.app.domain.model

import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainModelTest {

    private val ref = ProviderRef(ProviderId("demo"), "track-1")

    @Test
    fun `provider id accepts lowercase slugs only`() {
        ProviderId("radio-browser")
        assertThrows(IllegalArgumentException::class.java) { ProviderId("Demo") }
        assertThrows(IllegalArgumentException::class.java) { ProviderId("has space") }
        assertThrows(IllegalArgumentException::class.java) { ProviderId("") }
    }

    @Test
    fun `provider refs are equal by provider and external id`() {
        assertEquals(ProviderRef(ProviderId("demo"), "track-1"), ref)
        assertNotEquals(ProviderRef(ProviderId("other"), "track-1"), ref)
    }

    @Test
    fun `song requires a title and at least one provider ref`() {
        assertThrows(IllegalArgumentException::class.java) { song(title = " ") }
        assertThrows(IllegalArgumentException::class.java) { song(refs = emptySet()) }
    }

    @Test
    fun `song identity is independent of its provider refs`() {
        val a = song(id = SongId("melofy-1"), refs = setOf(ref))
        val b = song(id = SongId("melofy-1"), refs = setOf(ref, ProviderRef(ProviderId("other"), "x")))
        assertEquals(a.id, b.id)
        assertNotEquals(a, b)
    }

    @Test
    fun `search results report emptiness and present types`() {
        assertTrue(SearchResults.EMPTY.isEmpty)
        val results = SearchResults(songs = listOf(song()))
        assertFalse(results.isEmpty)
        assertEquals(setOf(SearchType.SONG), results.presentTypes)
    }

    @Test
    fun `playlist song count must not be negative`() {
        assertThrows(IllegalArgumentException::class.java) {
            Playlist(title = "Mix", owner = null, songCount = -1, artwork = null, refs = setOf(ref))
        }
    }

    private fun song(
        id: SongId = SongId("melofy-1"),
        title: String = "Song",
        refs: Set<ProviderRef> = setOf(ref),
    ) = Song(
        id = id,
        title = title,
        artists = listOf(ArtistCredit("Artist")),
        album = null,
        duration = 180.seconds,
        artwork = null,
        refs = refs,
    )
}
