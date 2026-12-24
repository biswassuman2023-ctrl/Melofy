package com.opentune.app.provider.youtube

import com.opentune.app.domain.model.CollectionKind
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodGroup
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Browse pages captured signed out on 2026-12-18 (scrubbed and trimmed; CLAUDE.md §11). */
class YouTubeBrowseMapperTest {

    private fun page(name: String): JsonElement = Json.parseToJsonElement(YouTubeFixtures.read("browse/$name.json"))

    @Test
    fun `moods and genres come apart, each with its colour and the page to open`() {
        val moods = YouTubeBrowseMapper.moods(page("moods"))
        val (mood, genre) = moods.partition { it.group == MoodGroup.MOOD }
        assertEquals(11, mood.size)
        assertEquals(38, genre.size)
        val chill = mood.first()
        assertEquals("Chill", chill.title)
        assertEquals("FEmusic_moods_and_genres_category", chill.ref.id)
        assertNotNull(chill.ref.params)
        assertEquals(4288988671L, chill.colour)
    }

    @Test
    fun `new releases give albums and singles, and music videos as songs`() {
        val releases = YouTubeBrowseMapper.releases(page("new_releases"))
        assertTrue(releases.albums.isNotEmpty())
        val single = releases.albums.first { it.title == "Sheru Bhai Trance" }
        assertEquals(CollectionKind.SINGLE, single.kind)
        assertEquals("DeeJay Hemant Raj", single.subtitle)
        assertTrue(single.ref.id.startsWith("MPREb_"))
        assertTrue(single.artwork!!.url.contains("w544-h544"))
        assertTrue(releases.albums.none { it.kind == CollectionKind.PLAYLIST })

        assertTrue(releases.videos.isNotEmpty())
        val video = releases.videos.first()
        assertEquals("youtube", video.ref.providerId.value)
        assertEquals(11, video.ref.externalId.length)
        assertTrue(video.artists.isNotEmpty())
        assertTrue("A view count is never an artist", video.artists.none { it.name.contains("views") })
    }

    @Test
    fun `shelves keep their heading and their playlists, and say who is in them`() {
        val shelves = YouTubeBrowseMapper.shelves(page("home"))
        assertEquals(listOf("India’s biggest hits", "Dancing on your own"), shelves.map { it.title })
        val first = shelves.first().collections.first()
        assertEquals("Uncut Bollywood", first.title)
        assertEquals(CollectionKind.PLAYLIST, first.kind)
        assertTrue(first.ref.id.startsWith("VL"))
        assertEquals("Arijit Singh, Pritam, Shreya Ghoshal, Irshad Kamil", first.subtitle)
    }

    @Test
    fun `a mood's page is shelves of its playlists`() {
        val shelves = YouTubeBrowseMapper.shelves(page("mood"))
        assertEquals("Coffee shop blends", shelves.first().title)
        assertTrue(shelves.all { it.collections.isNotEmpty() })
        // Their own "Playlist" label isn't repeated in the line under them.
        assertTrue(shelves.flatMap { it.collections }.none { it.subtitle.orEmpty().startsWith("Playlist") })
    }

    @Test
    fun `an album's songs carry the album, its artist and its cover`() {
        val ref = CollectionRef(YouTubeProvider.ID, "MPREb_test")
        val album = assertNotNullAnd(YouTubeBrowseMapper.collection(page("album"), ref))
        assertEquals("Bin Balam Ke Gori", album.card.title)
        assertEquals(CollectionKind.SINGLE, album.card.kind)
        assertEquals("Komal Chaudhary", album.card.subtitle)
        assertEquals("1 song • 7 minutes, 15 seconds", album.detail)
        val song = album.songs.single()
        assertEquals("AuCYk8HyCnE", song.ref.externalId)
        assertEquals(7.minutes + 15.seconds, song.duration)
        assertEquals("Bin Balam Ke Gori", song.album?.title)
        assertEquals(listOf("Komal Chaudhary"), song.artists.map { it.name })
        assertNotNull(song.artwork)
    }

    @Test
    fun `a playlist's songs keep their own artists and lengths`() {
        val ref = CollectionRef(YouTubeProvider.ID, "VLtest")
        val playlist = assertNotNullAnd(YouTubeBrowseMapper.collection(page("playlist"), ref))
        assertEquals(CollectionKind.PLAYLIST, playlist.card.kind)
        assertEquals(12, playlist.songs.size)
        val first = playlist.songs.first()
        assertEquals("Gehra Hua", first.title)
        assertEquals(listOf("Arijit Singh", "Armaan Khan", "Shashwat Sachdev", "Irshad Kamil"), first.artists.map { it.name })
        assertEquals(3.minutes + 51.seconds, first.duration)
        assertNull("A playlist is never given as a song's album", first.album)
    }

    @Test
    fun `a page with no header or songs is not a collection`() {
        assertNull(YouTubeBrowseMapper.collection(page("moods"), CollectionRef(YouTubeProvider.ID, "VLx")))
    }

    private fun <T> assertNotNullAnd(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
