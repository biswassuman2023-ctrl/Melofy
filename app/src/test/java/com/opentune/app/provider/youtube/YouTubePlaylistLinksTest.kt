package com.opentune.app.provider.youtube

import com.opentune.app.domain.model.LinkProblem
import com.opentune.app.provider.api.LinkReading
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubePlaylistLinksTest {

    private val id = "PLMC9KNkIncKtPzgY-5rmhvj7fax8fdxoj"

    @Test
    fun `playlist links are read, whatever else is in them`() {
        listOf(
            "https://music.youtube.com/playlist?list=$id",
            "https://music.youtube.com/playlist?list=$id&si=AbC_123-x&feature=shared",
            "https://music.youtube.com/playlist?si=AbC&list=$id#top",
            "https://www.youtube.com/playlist?list=$id",
            "https://youtube.com/playlist?list=$id",
            "https://m.youtube.com/playlist?list=$id&pp=x",
            "http://MUSIC.YouTube.com/playlist/?list=$id",
            "https://www.youtube.com/watch?v=kPa7bsKwL-c&list=$id&index=3",
            "https://youtu.be/kPa7bsKwL-c?list=$id",
            "https://music.youtube.com/browse/VL$id",
            "music.youtube.com/playlist?list=$id",
            "  Night Drive\nhttps://music.youtube.com/playlist?list=$id  ",
            "Listen to this (https://music.youtube.com/playlist?list=$id).",
        ).forEach { assertEquals(it, LinkReading.Playlist(id), YouTubePlaylistLinks.read(it)) }
    }

    @Test
    fun `albums and YouTube Music's own playlists are playlists too`() {
        listOf("OLAK5uy_kX1mF0aBcDeFgHiJkLmNoPqRsTuVwXyZ0", "RDCLAK5uy_krbBs7P2iEb30IODyVbiOXWyhZtAIX9Uk").forEach {
            assertEquals(LinkReading.Playlist(it), YouTubePlaylistLinks.read("https://music.youtube.com/playlist?list=$it"))
        }
    }

    @Test
    fun `other sites are refused, however much they look like YouTube`() {
        listOf(
            "https://example.com/playlist?list=$id",
            "https://music.youtube.com.example.com/playlist?list=$id",
            "https://music.youtube.com@example.com/playlist?list=$id",
            "https://example.com@music.youtube.com/playlist?list=$id",
            "https://notyoutube.com/playlist?list=$id",
            "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M",
        ).forEach { assertRefused(LinkProblem.OTHER_SITE, it) }
    }

    @Test
    fun `what isn't a playlist is named for what it is`() {
        listOf("", "   ", "night drive", id, "ftp://music.youtube.com/x", "https://").forEach { assertRefused(LinkProblem.NOT_A_LINK, it) }
        listOf(
            "https://music.youtube.com/watch?v=kPa7bsKwL-c",
            "https://music.youtube.com/channel/UCs72iRpTEuwV3y6pdWYLgiw",
            "https://music.youtube.com/browse/MPREb_abcdefghijk",
            "https://music.youtube.com/playlist",
            "https://music.youtube.com/playlist?list=",
            "https://music.youtube.com/playlist?list=PL",
            "https://music.youtube.com/playlist?list=PL../../secret12345",
            "https://www.youtube.com/redirect?q=https://music.youtube.com/playlist?list=$id",
        ).forEach { assertRefused(LinkProblem.NOT_A_PLAYLIST, it) }
        listOf("LM", "LL", "WL").forEach { assertRefused(LinkProblem.PERSONAL, "https://music.youtube.com/playlist?list=$it") }
        listOf("RDAMVMkPa7bsKwL-c", "RDTMAK5uy_kset8DisdE7LSD4TNjEVvrKRTmG7a56sY").forEach {
            assertRefused(LinkProblem.MIX, "https://music.youtube.com/watch?v=kPa7bsKwL-c&list=$it")
        }
    }

    private fun assertRefused(problem: LinkProblem, text: String) = assertEquals(text, LinkReading.Refused(problem), YouTubePlaylistLinks.read(text))
}
