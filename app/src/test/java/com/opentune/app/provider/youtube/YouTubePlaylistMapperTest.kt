package com.opentune.app.provider.youtube

import com.opentune.app.provider.api.LinkedPage
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pages of one public playlist, read signed out on 2026-12-24 (scrubbed; three rows of each kept), and small ones made up here. */
class YouTubePlaylistMapperTest {

    private fun saved(name: String) = Json.parseToJsonElement(YouTubeFixtures.read("browse/$name.json"))

    @Test
    fun `the first page has the playlist's name, owner, picture and size, and leads to the next`() {
        val page = YouTubePlaylistMapper.firstPage(saved("playlist_first_page"))!!
        val head = page.head!!
        assertEquals("Pop Music Playlist - Timeless Pop Songs (Updated Weekly 2027)", head.title)
        assertEquals("Redlist - Just Hits", head.owner)
        assertEquals("not its views, nor its hours", 200, head.songCount)
        assertNotNull(head.artworkUrl)
        assertEquals("the songs' own way on, not the suggestions'", "PAGE_TWO", page.next)

        assertEquals(listOf("Die With A Smile", "Save Your Tears", "APT."), page.tracks.map { it.title })
        val song = page.tracks.first().song!!
        assertEquals("kPa7bsKwL-c", song.ref.externalId)
        assertEquals(listOf("Lady Gaga", "Bruno Mars"), song.artists.map { it.name })
        assertEquals(4.minutes + 13.seconds, song.duration)
    }

    @Test
    fun `a later page goes on, and the last one leads nowhere`() {
        val page = YouTubePlaylistMapper.nextPage(saved("playlist_next_page"))!!
        assertNull(page.head)
        assertNull(page.next)
        assertEquals(listOf("I Like Me Better", "CHIHIRO", "thank u, next (Official Video)"), page.tracks.map { it.title })
    }

    @Test
    fun `a playlist that isn't there has no page`() {
        assertNull(YouTubePlaylistMapper.firstPage(saved("playlist_missing")))
        assertNull(YouTubePlaylistMapper.nextPage(saved("playlist_missing")))
    }

    @Test
    fun `an album's link has no header, so its songs name it`() {
        val page = YouTubePlaylistMapper.firstPage(saved("playlist_of_album"))!!
        assertEquals("Bin Balam Ke Gori", page.head!!.title)
        assertEquals("Komal Chaudhary", page.head!!.owner)
        assertNotNull(page.head!!.artworkUrl)
        assertEquals("Bin Balam Ke Gori", page.tracks.single().song!!.album!!.title)
    }

    @Test
    fun `greyed out songs and songs without a video stay, without a song to play`() {
        val page = page(row("Here", "aaaaaaaaaaa"), row("Greyed", "bbbbbbbbbbb", grey = true), row("Gone", null), row("Here", "aaaaaaaaaaa"))
        assertEquals(listOf("Here", "Greyed", "Gone", "Here"), page.tracks.map { it.title })
        assertEquals(listOf(true, false, false, true), page.tracks.map { it.song != null })
        assertNull(page.next)
    }

    @Test
    fun `an empty playlist is a page without songs`() {
        val page = page()
        assertEquals("Mine", page.head!!.title)
        assertTrue(page.tracks.isEmpty())
        assertNull(page.head!!.songCount)
    }

    @Test
    fun `large counts and the older kind of token are read`() {
        val body = """{"h":{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Mine"}]},
            "secondSubtitle":{"runs":[{"text":"4,999 songs"},{"text":" • "},{"text":"99+ hours"}]}}},
            "s":{"musicPlaylistShelfRenderer":{"contents":[${row("A", "aaaaaaaaaaa")}],
            "continuations":[{"nextContinuationData":{"continuation":"OLD"}}]}}}"""
        val page = YouTubePlaylistMapper.firstPage(Json.parseToJsonElement(body))!!
        assertEquals(4_999, page.head!!.songCount)
        assertEquals("OLD", page.next)
        val older = """{"continuationContents":{"musicPlaylistShelfContinuation":{"contents":[${row("B", "bbbbbbbbbbb")}],
            "continuations":[{"nextContinuationData":{"continuation":"OLD2"}}]}}}"""
        val next = YouTubePlaylistMapper.nextPage(Json.parseToJsonElement(older))!!
        assertEquals("OLD2", next.next)
        assertEquals("B", next.tracks.single().title)
    }

    private fun page(vararg rows: String): LinkedPage = YouTubePlaylistMapper.firstPage(
        Json.parseToJsonElement(
            """{"h":{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Mine"}]}}},
                "s":{"musicPlaylistShelfRenderer":{"contents":[${rows.joinToString()}]}}}""",
        ),
    )!!

    private fun row(title: String, video: String?, grey: Boolean = false): String {
        val policy = if (grey) """"musicItemRendererDisplayPolicy":"MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT",""" else ""
        val id = if (video == null) "" else """"playlistItemData":{"videoId":"$video"},"""
        return """{"musicResponsiveListItemRenderer":{$policy$id"flexColumns":[
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$title"}]}}},
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Someone"}]}}}]}}"""
    }
}
