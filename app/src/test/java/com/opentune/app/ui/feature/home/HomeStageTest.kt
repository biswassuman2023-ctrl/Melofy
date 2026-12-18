package com.opentune.app.ui.feature.home

import com.opentune.app.domain.model.Discovery
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.model.FavouriteSong
import com.opentune.app.domain.model.PlayedSong
import com.opentune.app.testing.SearchFixtures.song
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeStageTest {

    private fun at(hour: Int, minute: Int = 0) =
        dayPartAt(ZonedDateTime.of(2026, 12, 18, hour, minute, 0, 0, ZoneId.of("Asia/Kolkata")))

    private fun played(id: String, times: Int, at: Long) = PlayedSong(song(id, "Song $id"), Instant.ofEpochSecond(at), times)

    private fun starred(id: String, at: Long) = FavouriteSong(song(id, "Song $id"), Instant.ofEpochSecond(at))

    @Test
    fun `the greeting has three parts and the small hours are evening`() {
        assertEquals(DayPart.EVENING, at(4, 59))
        assertEquals(DayPart.MORNING, at(5))
        assertEquals(DayPart.MORNING, at(11, 59))
        assertEquals(DayPart.AFTERNOON, at(12))
        assertEquals(DayPart.AFTERNOON, at(16, 59))
        assertEquals(DayPart.EVENING, at(17))
        assertEquals(DayPart.EVENING, at(23, 59))
        assertEquals(DayPart.EVENING, at(0))
    }

    @Test
    fun `the carousel holds the most played songs, at least twice, most plays first`() {
        val featured = featuredFrom(
            listOf(played("a", 3, 10), played("b", 9, 5), played("c", 1, 50), played("d", 3, 20)),
            emptyList(),
        )
        assertEquals(listOf("b", "d", "a"), featured.map { it.song.id.value })
        assertEquals(FeaturedReason.Played(9), featured.first().reason)
    }

    @Test
    fun `the carousel holds at most eight songs`() {
        val featured = featuredFrom((1..12).map { played("s$it", 2 + it, it.toLong()) }, listOf(starred("f", 1)))
        assertEquals(MAX_FEATURED, featured.size)
        assertTrue(featured.none { it.reason == FeaturedReason.Favourite })
    }

    @Test
    fun `the newest favourites fill the carousel up to three, without repeating a song`() {
        val featured = featuredFrom(
            listOf(played("a", 4, 10)),
            listOf(starred("old", 1), starred("a", 9), starred("new", 5), starred("mid", 3)),
        )
        assertEquals(listOf("a", "new", "mid"), featured.map { it.song.id.value })
        assertEquals(FeaturedReason.Favourite, featured[1].reason)
    }

    @Test
    fun `recently played is newest first, leaves out the carousel's songs and holds six`() {
        val history = listOf(played("a", 5, 100)) + (1..9).map { played("r$it", 1, it.toLong()) }
        val featured = featuredFrom(history, emptyList())
        val recent = recentFrom(history, featured)
        assertEquals(MAX_RECENT, recent.size)
        assertEquals("r9", recent.first().id.value)
        assertTrue(recent.none { it.id.value == "a" })
    }

    @Test
    fun `nothing played or starred is empty, a history that can't be read has failed`() {
        assertEquals(HomeStage.Empty(), homeStage(emptyList(), emptyList()))
        assertEquals(HomeStage.Failed, homeStage(null, listOf(starred("f", 1))))
    }

    @Test
    fun `favourites alone still give a carousel`() {
        val stage = homeStage(emptyList(), listOf(starred("f", 1))) as HomeStage.Ready
        assertEquals(listOf("f"), stage.featured.map { it.song.id.value })
        assertTrue(stage.recent.isEmpty())
    }

    @Test
    fun `songs played once give recently played and no carousel`() {
        val stage = homeStage(listOf(played("a", 1, 1), played("b", 1, 2)), emptyList()) as HomeStage.Ready
        assertTrue(stage.featured.isEmpty())
        assertEquals(listOf("b", "a"), stage.recent.map { it.id.value })
    }

    private fun found(count: Int) = Discovery.Found((1..count).map { song("d$it", "Found $it", "Artist $it", cover = "https://covers/d$it") })

    @Test
    fun `a new listener's carousel is songs to discover, with more below it`() {
        val stage = homeStage(emptyList(), emptyList(), found(14)) as HomeStage.Ready
        assertEquals(MAX_FEATURED, stage.featured.size)
        assertTrue(stage.featured.all { it.reason == FeaturedReason.Discover })
        assertEquals((9..14).map { "d$it" }, stage.discover.map { it.id.value })
    }

    @Test
    fun `one, two and three songs to discover all go in the carousel, more leave six below`() {
        for (count in 1..3) {
            val stage = homeStage(emptyList(), emptyList(), found(count)) as HomeStage.Ready
            assertEquals(count, stage.featured.size)
            assertTrue(stage.discover.isEmpty())
        }
        assertEquals(listOf(3, 3, 3, 4, 6, 8, 8), listOf(4, 6, 9, 10, 12, 14, 20).map { discoverCards(it) })
    }

    @Test
    fun `a listener with a few songs of their own has them first, topped up to three`() {
        val stage = homeStage(emptyList(), listOf(starred("f", 1)), found(5)) as HomeStage.Ready
        assertEquals(listOf("f", "d1", "d2"), stage.featured.map { it.song.id.value })
        assertEquals(FeaturedReason.Favourite, stage.featured.first().reason)
        assertTrue(stage.discover.isEmpty())
    }

    @Test
    fun `songs to discover never repeat a song shown already`() {
        val played = listOf(PlayedSong(song("d1", "Found 1", cover = "x"), Instant.ofEpochSecond(5), 1))
        val stage = homeStage(played, emptyList(), found(4)) as HomeStage.Ready
        assertEquals(listOf("d1"), stage.recent.map { it.id.value })
        assertTrue(stage.featured.none { it.song.id.value == "d1" })
    }

    @Test
    fun `three songs of their own ask for nothing to discover`() {
        val starred = listOf(starred("a", 3), starred("b", 2), starred("c", 1))
        assertTrue(!needsDiscovery(emptyList(), starred))
        assertTrue(needsDiscovery(emptyList(), starred.take(2)))
        assertTrue(!needsDiscovery(null, emptyList()))
        val stage = homeStage(emptyList(), starred, found(5)) as HomeStage.Ready
        assertTrue(stage.featured.none { it.reason == FeaturedReason.Discover })
    }

    @Test
    fun `waiting for songs to discover with nothing else is loading, and none says why`() {
        assertEquals(HomeStage.Loading, homeStage(emptyList(), emptyList(), Discovery.Loading))
        assertEquals(HomeStage.Empty(DiscoveryGap.OFFLINE), homeStage(emptyList(), emptyList(), Discovery.Missing(DiscoveryGap.OFFLINE)))
        val played = listOf(played("a", 1, 1))
        assertEquals(HomeStage.Ready(emptyList(), listOf(played[0].song)), homeStage(played, emptyList(), Discovery.Loading))
    }
}
