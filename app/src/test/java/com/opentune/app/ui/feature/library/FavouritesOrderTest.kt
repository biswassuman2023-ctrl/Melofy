package com.opentune.app.ui.feature.library

import com.opentune.app.domain.model.FavouriteSong
import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.testing.SearchFixtures.song
import java.time.Instant
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class FavouritesOrderTest {

    private val favourites = listOf(
        favourite("z", "Zebra", "émile", added = 4, plays = 1),
        favourite("e", "Éclat", "Zoe", added = 3, plays = 7),
        favourite("a", "apple", null, added = 2, plays = 0),
        favourite("f", "Fern", "Eva", added = 1, plays = 1),
    )

    @Test
    fun `the newest comes first`() = assertEquals("zeaf", order(FavouritesSort.RECENTLY_ADDED))

    @Test
    fun `titles follow the language, not the code of their letters`() = assertEquals("aefz", order(FavouritesSort.TITLE))

    @Test
    fun `artists follow the language too, and a song without one comes last`() = assertEquals("zfea", order(FavouritesSort.ARTIST))

    @Test
    fun `the most played comes first, and the newest among equals`() = assertEquals("ezfa", order(FavouritesSort.MOST_PLAYED))

    @Test
    fun `swedish puts its own letters at the end`() {
        val songs = listOf(favourite("o", "Öland", "x", 1, 0), favourite("z", "Zon", "x", 2, 0))
        assertEquals("zo", songs.sortedFor(FavouritesSort.TITLE, Locale.forLanguageTag("sv")).joinToString("") { it.song.id.value })
        assertEquals("oz", songs.sortedFor(FavouritesSort.TITLE, Locale.GERMAN).joinToString("") { it.song.id.value })
    }

    private fun order(sort: FavouritesSort) = favourites.sortedFor(sort, Locale.ENGLISH).joinToString("") { it.song.id.value }

    private fun favourite(id: String, title: String, artist: String?, added: Long, plays: Int) =
        FavouriteSong(song(id, title, artist), Instant.ofEpochMilli(added), plays)
}
