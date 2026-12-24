package com.opentune.app.provider.youtube

import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.provider.api.CatalogSong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class YouTubeSearchMapperTest {

    private val bohemian = YouTubeSearchMapper.songs(fixture(YouTubeFixtures.SONGS_BOHEMIAN_RHAPSODY), limit = 50)
    private val clairDeLune = YouTubeSearchMapper.songs(fixture(YouTubeFixtures.SONGS_CLAIR_DE_LUNE), limit = 50)

    @Test
    fun `maps every song row of a songs search`() {
        assertEquals(20, bohemian.size)
        assertEquals(20, clairDeLune.size)
        assertTrue(bohemian.all { it.ref.providerId == YouTubeProvider.ID })
    }

    @Test
    fun `maps title, artist, album, duration, artwork and video id`() {
        val expected = CatalogSong(
            ref = YouTubeProvider.ref("BSTsnWoslP4"),
            title = "Bohemian Rhapsody",
            artists = listOf(ArtistCredit("Queen", YouTubeProvider.ref("UCEPMVbUzImPl4p8k4LkGevA"))),
            album = AlbumCredit("A Night At The Opera", YouTubeProvider.ref("MPREb_eEpQf8QskKl")),
            duration = 5.minutes + 55.seconds,
            artwork = Artwork(
                "https://yt3.googleusercontent.com/nLn1gxvYiZqzXOY9HyUXVXbFtmR5nhY8sDpbvBT1aw-Ejjsz__Nz90sZoc4nZgff2sf8" +
                    "WjowuVRVBlBTww=w544-h544-l90-rj",
            ),
        )
        assertEquals(expected, bohemian.first())
    }

    @Test
    fun `a song YouTube marks explicit is marked so, and the others aren't`() {
        assertEquals(listOf("_Xsu44ppnFQ"), bohemian.filter { it.explicit }.map { it.ref.externalId })
    }

    @Test
    fun `splits several artists joined by commas and ampersands`() {
        val song = bohemian.single { it.ref.externalId == "5eerN0oN_oU" }
        assertEquals(
            listOf("Royal Philharmonic Orchestra", "Royal Choral Society", "Louis Clark"),
            song.artists.map { it.name },
        )
        assertTrue(song.artists.all { it.ref != null })
    }

    @Test
    fun `keeps an artist that has no link, without a ref`() {
        val song = clairDeLune.single { it.ref.externalId == "ciSe9T6SOEU" }
        assertEquals(listOf("Norwegian Wood", "Claude Debussy"), song.artists.map { it.name })
        assertEquals(listOf(true, false), song.artists.map { it.ref != null })
    }

    @Test
    fun `reads durations of an hour`() {
        val song = clairDeLune.single { it.ref.externalId == "-R29EvPqq_Q" }
        assertEquals(59.minutes + 21.seconds, song.duration)
    }

    @Test
    fun `respects the limit`() {
        val songs = YouTubeSearchMapper.songs(fixture(YouTubeFixtures.SONGS_BOHEMIAN_RHAPSODY), limit = 3)
        assertEquals(listOf("BSTsnWoslP4", "fghk9cHoEXI", "ODNWNu6SrbU"), songs.map { it.ref.externalId })
    }

    @Test
    fun `skips rows without a video id or title and keeps the rest`() {
        val response = parse(
            """{"contents":[
              {"musicResponsiveListItemRenderer":{"flexColumns":[${column("""{"text":"No id"}""")}]}},
              {"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"blankTitle1"},
                "flexColumns":[${column("""{"text":"  "}""")}]}},
              {"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"onlyTitle01"},
                "flexColumns":[${column("""{"text":"Only a title"}""")}]}}
            ]}""",
        )
        val songs = YouTubeSearchMapper.songs(response, limit = 10)
        assertEquals(
            listOf(CatalogSong(YouTubeProvider.ref("onlyTitle01"), "Only a title", emptyList(), null, null, null)),
            songs,
        )
    }

    @Test
    fun `falls back to the title's watch endpoint for the video id`() {
        val run = """{"text":"Song","navigationEndpoint":{"watchEndpoint":{"videoId":"fromWatch01"}}}"""
        val response = parse("""{"musicResponsiveListItemRenderer":{"flexColumns":[${column(run)}]}}""")
        assertEquals("fromWatch01", YouTubeSearchMapper.songs(response, limit = 1).single().ref.externalId)
    }

    @Test
    fun `returns nothing for a response without song rows`() {
        assertTrue(YouTubeSearchMapper.songs(parse("""{"contents":{}}"""), limit = 10).isEmpty())
        assertTrue(YouTubeSearchMapper.songs(parse("[]"), limit = 10).isEmpty())
    }

    @Test
    fun `maps plain suggestions and ignores rich song and artist entries`() {
        assertEquals(
            listOf(
                "bohemia",
                "bohemian rhapsody",
                "bohemia song",
                "bohemia dil",
                "bohemia new song",
                "bohemian rhapsody queen",
            ),
            YouTubeSearchMapper.suggestions(fixture(YouTubeFixtures.SUGGESTIONS_BOHEM)),
        )
    }

    @Test
    fun `parses durations and rejects anything else`() {
        assertEquals(5.minutes + 55.seconds, YouTubeSearchMapper.parseDuration("5:55"))
        assertEquals(62.minutes + 3.seconds, YouTubeSearchMapper.parseDuration("1:02:03"))
        assertNull(YouTubeSearchMapper.parseDuration("2.7B plays"))
        assertNull(YouTubeSearchMapper.parseDuration("5:5"))
        assertNull(YouTubeSearchMapper.parseDuration(""))
    }

    @Test
    fun `asks YouTube image hosts for large artwork and leaves other urls alone`() {
        assertEquals(
            "https://yt3.googleusercontent.com/abc=w544-h544-l90-rj",
            YouTubeSearchMapper.largeArtworkUrl("https://yt3.googleusercontent.com/abc=w120-h120-l90-rj"),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w544-h544",
            YouTubeSearchMapper.largeArtworkUrl("https://lh3.googleusercontent.com/abc=w60-h60"),
        )
        assertEquals(
            "https://yt3.ggpht.com/abc=w544-h544-l90-rj",
            YouTubeSearchMapper.largeArtworkUrl("https://yt3.ggpht.com/abc=w226-h226-l90-rj"),
        )
        // No size suffix, or not a YouTube image host: unchanged.
        val unchanged = listOf(
            "https://yt3.googleusercontent.com/abc",
            "https://i.ytimg.com/vi/BSTsnWoslP4/hqdefault.jpg",
            "https://example.com/cover=w120-h120.jpg",
            "https://googleusercontent.com.example.org/abc=w120-h120",
        )
        unchanged.forEach { assertEquals(it, YouTubeSearchMapper.largeArtworkUrl(it)) }
    }

    private fun column(vararg runs: String) =
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[${runs.joinToString(",")}]}}}"""

    private fun parse(json: String): JsonElement = Json.parseToJsonElement(json)

    private fun fixture(name: String): JsonElement = parse(YouTubeFixtures.read(name))
}
