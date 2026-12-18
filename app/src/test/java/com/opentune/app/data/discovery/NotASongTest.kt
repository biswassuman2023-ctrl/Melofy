package com.opentune.app.data.discovery

import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import java.io.File
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The filter against what YouTube really returned for "80s hits" and "top hits" in the live check
 * of 2026-12-18 (`resources/discovery/live-2026-12-18.json`, the 37 songs Melofy saved then),
 * and against made-up songs that carry list words but are real single songs.
 */
class NotASongTest {

    private val live: List<Song> by lazy {
        val file = File(requireNotNull(javaClass.classLoader?.getResource("discovery/live-2026-12-18.json")).toURI())
        val saved = requireNotNull(file.readPool()).songs
        saved.mapIndexed { index, it -> requireNotNull(it.toSong(SongId("live-$index"))) }
    }

    private fun song(title: String, artist: String, minutes: Double = 4.0, album: String? = null) = Song(
        id = SongId(title),
        title = title,
        artists = artist.split(", ").map { ArtistCredit(it) },
        album = album?.let { AlbumCredit(it) },
        duration = (minutes * 60).toInt().seconds,
        artwork = Artwork("https://covers/x"),
        refs = setOf(ProviderRef(ProviderId("youtube"), title)),
    )

    @Test
    fun `of the 37 live results the 18 real songs stay and the 19 compilations go`() {
        val verdicts = live.map { it to notASong(it) }
        verdicts.forEach { (song, why) -> println("${why ?: "KEPT"} | ${song.title} | ${song.artists.joinToString { it.name }}") }
        val kept = verdicts.filter { it.second == null }.map { it.first.title }
        assertEquals(
            listOf(
                "Let's Groove", "O Mere Dil Ke Chain", "Chura Liya Hai Tumne Jo Dil Ko", "Khwab Ho Tum Ya Koi Haqeeqat",
                "Tu Is Tarah Se Mere Zindagi Main", "Chala Jata Hoon", "Tumse Milkar Na Jane", "Hotel California",
                "Head Over Heels", "Ms. Jackson", "Another Day in Paradise", "Dirty Laundry", "Candy Rain",
                "Main Koi Aisa Geet Gaoon", "Kaadhal Rojave", "Pour Some Sugar On Me", "Have You Ever Seen The Rain",
                "Cheri Cheri Lady",
            ),
            kept,
        )
        assertEquals(19, verdicts.count { it.second != null })
    }

    @Test
    fun `the live compilations are rejected for the reason that shows`() {
        val why = live.associate { it.title + " | " + it.artists.first().name to notASong(it) }
        assertEquals(NotASong.TOO_LONG, why["Full Mix Bonus : Nostalgie 80 (Album Complet) | Nostalgie 80"])
        assertEquals(NotASong.TOO_LONG, why["Top 100 Songs 2026 (Billboard 2026 Top 100 & Top Hits) | ELIE.D"])
        assertEquals(NotASong.COLLECTION_NAME, why["Top 5 Hits Mashup | Dilpreet Dhillon"])
        assertEquals(NotASong.LIST_CHANNEL, why["Top Hits List | Top Hits 2023"])
        assertEquals(NotASong.LIST_CHANNEL, why["Top Hits Music Mix | Instrumental Music"])
    }

    @Test
    fun `the long live compilations would go by their names alone, had no length been given`() {
        val long = live.filter { notASong(it) == NotASong.TOO_LONG }
        assertEquals(5, long.size)
        long.forEach { assertTrue(it.title, notASong(it.copy(duration = null)) in setOf(NotASong.COLLECTION_NAME, NotASong.LIST_TITLE)) }
    }

    @Test
    fun `short keyword uploads go even when they are as short as a song`() {
        assertEquals(NotASong.LIST_CHANNEL, notASong(song("Viral Top Hits", "Top Hits 2023, Best Songs Of 2023, 2023 Playlist", 1.9)))
        assertEquals(NotASong.COLLECTION_NAME, notASong(song("Top Hits Playlist", "Top Hit Songs, Top 100 Songs, Top 10 Songs", 1.8)))
        assertEquals(NotASong.LIST_TITLE, notASong(song("Best Songs Of 2024", "Sunny Days")))
        assertEquals(NotASong.LIST_TITLE, notASong(song("Chill Hits Mix", "Late Radio")))
        assertEquals(NotASong.COLLECTION_NAME, notASong(song("Deep House | 2 Hours", "Studio Nine")))
        assertEquals(NotASong.COLLECTION_NAME, notASong(song("80s Nonstop", "Retro Lane", 9.0)))
    }

    @Test
    fun `real songs with one list word, a year, or a long running time stay`() {
        listOf(
            song("Hits Different", "Taylor Swift"),
            song("1999", "Prince", 6.2),
            song("Radio Ga Ga", "Queen", 5.8),
            song("Top of the World", "Carpenters"),
            song("Video Killed the Radio Star", "The Buggles"),
            song("Best Song Ever", "One Direction"),
            song("The Best", "Tina Turner", 5.5),
            song("November Rain", "Guns N' Roses", 8.9),
            song("Bohemian Rhapsody", "Queen", 5.9, album = "Greatest Hits"),
            song("Flowers", "Miley Cyrus", 3.3, album = "Now That's What I Call Music! 2023"),
            song("Summer of '69", "Bryan Adams"),
            song("Mix Tape", "Jimmy Eat World"),
            song("Shine On You Crazy Diamond (Parts I-V)", "Pink Floyd", 13.5),
            song("Hip Hop Hooray", "Naughty by Nature"),
        ).forEach { assertNull(it.title, notASong(it)) }
    }

    @Test
    fun `the pool from the live results keeps the real songs, enough for the carousel and the list`() {
        val pool = discoveryPool(live)
        assertEquals(18, pool.size)
        val picks = discoveryPicks(pool, seed = 1)
        assertEquals(MOST_PICKED, picks.size)
        assertTrue(picks.take(8).map { it.artists.first().name }.toSet().size == 8)
    }

    @Test
    fun `artists named null or nothing are left out, and a song with no named artist is dropped`() {
        val pool = discoveryPool(
            listOf(
                song("FRUTIGER FUNK", "null, DJ AURAX"),
                song("Nameless", "null"),
                song("Blank", " "),
                song("Nullsound", "Nullsound"),
            ),
        )
        assertEquals(listOf("FRUTIGER FUNK", "Nullsound"), pool.map { it.title })
        assertEquals(listOf("DJ AURAX"), pool.first().artists.map { it.name })
    }

    @Test
    fun `no query asks for hits, top, best or songs`() {
        assertTrue(DiscoveryQueries.ALL.none { query -> listOf("hits", "top", "best", "songs").any { it in query.split(" ") } })
    }
}
