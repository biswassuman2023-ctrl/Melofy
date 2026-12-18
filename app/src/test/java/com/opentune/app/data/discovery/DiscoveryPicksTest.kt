package com.opentune.app.data.discovery

import com.opentune.app.testing.SearchFixtures.song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryPicksTest {

    private fun found(id: String, title: String, artist: String, cover: String? = "https://covers/$id") = song(id, title, artist, cover)

    @Test
    fun `songs without a cover, repeated recordings and karaoke or sped-up versions are left out`() {
        val pool = discoveryPool(
            listOf(
                found("a", "Night Bus Home", "Low Signal"),
                found("b", "Night Bus Home (Official Video)", "Low Signal - Topic"),
                found("c", "Hollow", "Idris", cover = null),
                found("d", "Glasshouse (Karaoke Version)", "Mere"),
                found("e", "Glasshouse - Sped Up", "Mere"),
                found("f", "Glasshouse", "Mere"),
                found("g", "Night Bus Home", "Other Band"),
            ),
        )
        assertEquals(listOf("a", "f", "g"), pool.map { it.id.value })
    }

    @Test
    fun `the first picks are all by different artists, and the same seed gives the same order`() {
        val pool = (1..4).flatMap { artist -> (1..3).map { found("a$artist-$it", "Song $it", "Artist $artist") } }
        val picks = discoveryPicks(pool, seed = 7, count = 8)
        assertEquals(8, picks.size)
        assertEquals(4, picks.take(4).map { it.artists.first().name }.toSet().size)
        assertEquals(picks, discoveryPicks(pool, seed = 7, count = 8))
        assertNotEquals(picks, discoveryPicks(pool, seed = 8, count = 8))
    }

    @Test
    fun `fewer songs than asked for gives them all, each once`() {
        val pool = listOf(found("a", "One", "A"), found("b", "Two", "A"))
        assertEquals(setOf("a", "b"), discoveryPicks(pool, seed = 1).map { it.id.value }.toSet())
        assertTrue(discoveryPicks(emptyList(), seed = 1).isEmpty())
    }

    @Test
    fun `each day asks three kinds of music, and the next day three others`() {
        val today = DiscoveryQueries.forDay(20_000)
        val tomorrow = DiscoveryQueries.forDay(20_001)
        assertEquals(3, today.toSet().size)
        assertTrue(today.none { it in tomorrow })
        assertEquals(today, DiscoveryQueries.forDay(20_000))
    }
}
