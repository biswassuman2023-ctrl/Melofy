package com.opentune.app.provider.youtube

import com.opentune.app.domain.model.Artwork
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.provider.api.LinkedHead
import com.opentune.app.provider.api.LinkedPage
import com.opentune.app.provider.api.LinkedTrack
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Reads a playlist page by page for an import (seen live on 2026-12-24):
 * - the first page has a header and the song shelf (`musicPlaylistShelfRenderer`). The shelf's last
 *   item is a `continuationItemRenderer` with the next page's token. The page's other tokens lead to
 *   suggestions and are never followed.
 * - a later page is an `appendContinuationItemsAction`, ending with a token in the same way, or not.
 * - an album opened as a playlist has the shelf but no header: its rows name the album.
 * - a playlist nobody else may open, or that isn't there, answers with no contents at all.
 * Nothing is dropped here but rows without a title: a repeat stays, and a song that can't be played
 * is a track without a song.
 */
internal object YouTubePlaylistMapper {

    /** Null when the page holds no playlist. */
    fun firstPage(response: JsonElement): LinkedPage? {
        val shelf = SHELVES.firstNotNullOfOrNull { response.findAll(it).firstOrNull() }
        val header = response.findAll(HEADER).firstOrNull() ?: return shelf?.let(::album)
        val title = header.obj("title")?.runsText()?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val owner = header.obj("facepile")?.obj("avatarStackViewModel")?.obj("text")?.string("content")
            ?: header.obj("straplineTextOne")?.runsText()
        val head = LinkedHead(
            title = title,
            owner = owner?.trim()?.takeIf(String::isNotEmpty),
            artworkUrl = header.obj("thumbnail")?.largestThumbnail()?.let(YouTubeSearchMapper::largeArtworkUrl),
            songCount = header.obj("secondSubtitle")?.array("runs")?.firstNotNullOfOrNull { songCount(it.text()) },
        )
        return page(head, shelf?.array("contents").orEmpty(), shelf)
    }

    private fun album(shelf: JsonObject): LinkedPage? {
        val page = page(null, shelf.array("contents").orEmpty(), shelf)
        val songs = page.tracks.mapNotNull { it.song }
        val title = songs.firstNotNullOfOrNull { it.album?.title } ?: return null
        val artist = songs.map { song -> song.artists.joinToString { it.name } }.distinct().singleOrNull()?.ifBlank { null }
        return page.copy(head = LinkedHead(title, artist, page.tracks.firstNotNullOfOrNull { it.artworkUrl }, songCount = null))
    }

    /** Null when the answer isn't a page of songs. */
    fun nextPage(response: JsonElement): LinkedPage? {
        response.findAll(APPENDED).firstOrNull()?.let { return page(null, it.array("continuationItems").orEmpty(), it) }
        val older = response.findAll(OLDER_PAGE).firstOrNull() ?: return null
        return page(null, older.array("contents").orEmpty(), older)
    }

    private fun page(head: LinkedHead?, items: List<JsonElement>, shelf: JsonObject?) = LinkedPage(
        head = head,
        tracks = items.mapNotNull { item -> item.obj(ROW)?.let(::track) },
        next = items.lastOrNull()?.obj("continuationItemRenderer")?.findAll("continuationCommand")?.firstOrNull()?.string("token")
            ?: shelf?.array("continuations")?.firstNotNullOfOrNull { it.obj("nextContinuationData")?.string("continuation") },
    )

    private fun track(row: JsonObject): LinkedTrack? {
        val columns = row.array("flexColumns").orEmpty()
            .map { it.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")?.array("runs") }
        val titleRuns = columns.getOrNull(0) ?: return null
        val title = titleRuns.joinToString("") { it.text() }.trim().ifEmpty { return null }
        val artists = columns.getOrNull(1)?.splitOnBullets()?.firstOrNull()?.let(YouTubeSearchMapper::artists).orEmpty()
        val artwork = row.obj("thumbnail")?.largestThumbnail()?.let(YouTubeSearchMapper::largeArtworkUrl)
        val videoId = row.obj("playlistItemData")?.string("videoId")
            ?: titleRuns.firstNotNullOfOrNull { it.obj("navigationEndpoint")?.obj("watchEndpoint")?.string("videoId") }
        val greyedOut = row.string("musicItemRendererDisplayPolicy") == GREYED_OUT
        val song = if (greyedOut || videoId.isNullOrBlank()) {
            null
        } else {
            CatalogSong(
                ref = YouTubeProvider.ref(videoId),
                title = title,
                artists = artists,
                album = columns.getOrNull(2)?.firstNotNullOfOrNull(YouTubeSearchMapper::albumOrNull),
                duration = row.array("fixedColumns")?.firstOrNull()?.obj("musicResponsiveListItemFixedColumnRenderer")
                    ?.obj("text")?.runsText()?.trim()?.let(YouTubeSearchMapper::parseDuration),
                artwork = artwork?.let(::Artwork),
            )
        }
        return LinkedTrack(title, artists.joinToString { it.name }.ifBlank { null }, artwork, song)
    }

    /** "200 tracks" or "1,234 songs"; not "1B views" or "12 hours". */
    private fun songCount(text: String): Int? =
        COUNT.matchEntire(text.trim())?.groupValues?.get(1)?.filter(Char::isDigit)?.toIntOrNull()

    private const val HEADER = "musicResponsiveHeaderRenderer"
    private const val ROW = "musicResponsiveListItemRenderer"
    private const val APPENDED = "appendContinuationItemsAction"
    private const val OLDER_PAGE = "musicPlaylistShelfContinuation"
    private const val GREYED_OUT = "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT"

    /** A playlist's songs, or an album's. */
    private val SHELVES = listOf("musicPlaylistShelfRenderer", "musicShelfRenderer")
    private val COUNT = Regex("""([\d.,\s]*\d)\s*(?:songs?|tracks?|videos?)""", RegexOption.IGNORE_CASE)
}
