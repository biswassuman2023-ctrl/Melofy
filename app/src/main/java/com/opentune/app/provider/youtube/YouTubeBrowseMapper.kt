package com.opentune.app.provider.youtube

import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionCard
import com.opentune.app.domain.model.CollectionKind
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.domain.model.MoodGroup
import com.opentune.app.provider.api.CatalogCollection
import com.opentune.app.provider.api.CatalogReleases
import com.opentune.app.provider.api.CatalogSong
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Reads YouTube Music's browse pages (signed out) into Melofy's models:
 * - shelves (`musicCarouselShelfRenderer`): a heading and `musicTwoRowItemRenderer` cards. A card
 *   links to an album (`MUSIC_PAGE_TYPE_ALBUM`; its subtitle starts "Single", "EP" or "Album"), a
 *   playlist (`MUSIC_PAGE_TYPE_PLAYLIST`), or plays a video (`watchEndpoint`, a music video).
 * - moods and genres (`gridRenderer` of `musicNavigationButtonRenderer`): the first grid holds the
 *   moods, the ones after it the genres.
 * - an album or playlist page: `musicResponsiveHeaderRenderer` (title; kind and year; artist line;
 *   "n songs • length") and its rows (`musicResponsiveListItemRenderer`).
 * Anything that can't be read is left out, never guessed.
 */
internal object YouTubeBrowseMapper {

    /** New releases: its "Albums & singles" cards, and the music videos of its video shelf. */
    fun releases(response: JsonElement): CatalogReleases {
        val cards = response.findAll(CARD)
        return CatalogReleases(
            albums = cards.mapNotNull(::collectionOrNull).filter { it.kind != CollectionKind.PLAYLIST }.distinctBy { it.ref },
            videos = cards.mapNotNull(::videoOrNull).distinctBy { it.ref },
        )
    }

    /** Shelves of playlists and albums, in page order; a shelf with none is left out. */
    fun shelves(response: JsonElement): List<BrowseShelf> =
        response.findAll(SHELF).mapNotNull { shelf ->
            val title = shelf.obj("header")?.obj(SHELF_HEADER)?.obj("title")?.runsText()?.trim()
            val cards = shelf.array("contents").orEmpty().mapNotNull { it.obj(CARD)?.let(::collectionOrNull) }.distinctBy { it.ref }
            if (title.isNullOrEmpty() || cards.isEmpty()) null else BrowseShelf(title, cards)
        }

    fun moods(response: JsonElement): List<MoodCategory> =
        response.findAll(GRID).flatMapIndexed { index, grid ->
            val group = if (index == 0) MoodGroup.MOOD else MoodGroup.GENRE
            grid.array("items").orEmpty().mapNotNull { it.obj(MOOD_BUTTON)?.let { button -> moodOrNull(button, group) } }
        }.distinctBy { it.ref }

    /** An album's or playlist's page. Null when it has no header or no song that can be played. */
    fun collection(response: JsonElement, ref: CollectionRef): CatalogCollection? {
        val header = response.findAll(PAGE_HEADER).firstOrNull() ?: return null
        val title = header.obj("title")?.runsText()?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val subtitleRuns = header.obj("subtitle")?.array("runs")?.splitOnBullets().orEmpty()
        val kind = kindOf(subtitleRuns.firstOrNull()?.joinToString("") { it.text() })
        val artist = header.obj("straplineTextOne")?.runsText()?.trim()?.takeIf(String::isNotEmpty)
        val artwork = header.obj("thumbnail")?.largestThumbnail()?.let { Artwork(YouTubeSearchMapper.largeArtworkUrl(it)) }
        val card = CollectionCard(ref, kind ?: CollectionKind.PLAYLIST, title, artist, artwork)
        val album = if (card.kind == CollectionKind.PLAYLIST) null else AlbumCredit(title, YouTubeProvider.ref(ref.id))
        val albumArtists = artist?.let { listOf(ArtistCredit(it)) }.orEmpty()
        val songs = response.findAll(ROW).mapNotNull { row -> rowSong(row, album, albumArtists, artwork) }.distinctBy { it.ref }
        if (songs.isEmpty()) return null
        val detail = header.obj("secondSubtitle")?.runsText()?.trim()?.takeIf(String::isNotEmpty)
        return CatalogCollection(card, songs, detail)
    }

    private fun collectionOrNull(card: JsonObject): CollectionCard? {
        val browse = card.obj("navigationEndpoint")?.obj("browseEndpoint") ?: return null
        val id = browse.string("browseId")?.takeIf(String::isNotBlank) ?: return null
        val title = card.obj("title")?.runsText()?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val subtitle = card.obj("subtitle")?.array("runs")?.splitOnBullets().orEmpty()
        val kind = when (browse.pageType()) {
            PAGE_TYPE_ALBUM -> kindOf(subtitle.firstOrNull()?.joinToString("") { it.text() }) ?: CollectionKind.ALBUM
            PAGE_TYPE_PLAYLIST -> CollectionKind.PLAYLIST
            else -> return null
        }
        // An album's subtitle starts with its kind ("Single • Artist"); a playlist's is all names.
        // A mood's playlists start theirs with "Playlist" too ("Playlist • YouTube Music"): that is dropped.
        val labelled = kindOf(subtitle.firstOrNull()?.joinToString("") { it.text() }) != null
        val names = if (kind == CollectionKind.PLAYLIST && !labelled) subtitle else subtitle.drop(1)
        val line = names.joinToString(" $BULLET ") { group -> group.joinToString("") { it.text() }.trim() }.trim()
        val artwork = card.obj("thumbnailRenderer")?.largestThumbnail()?.let { Artwork(YouTubeSearchMapper.largeArtworkUrl(it)) }
        return CollectionCard(
            ref = CollectionRef(YouTubeProvider.ID, id, browse.string("params")),
            kind = kind,
            title = title,
            subtitle = line.takeIf(String::isNotEmpty),
            artwork = artwork,
        )
    }

    /** A card that plays a music video: its sound becomes a song like any other. */
    private fun videoOrNull(card: JsonObject): CatalogSong? {
        val watch = card.obj("navigationEndpoint")?.obj("watchEndpoint") ?: return null
        val videoId = watch.string("videoId")?.takeIf(String::isNotBlank) ?: return null
        val type = watch.obj("watchEndpointMusicSupportedConfigs")?.obj("watchEndpointMusicConfig")?.string("musicVideoType")
        if (type !in MUSIC_VIDEOS) return null
        val title = card.obj("title")?.runsText()?.trim()?.takeIf(String::isNotEmpty) ?: return null
        // "Artist • 292K views": the artists are the runs before the first bullet.
        val artists = card.obj("subtitle")?.array("runs")?.splitOnBullets()?.firstOrNull()
            ?.let(YouTubeSearchMapper::artists).orEmpty()
        val artwork = card.obj("thumbnailRenderer")?.largestThumbnail()?.let(::Artwork)
        return CatalogSong(YouTubeProvider.ref(videoId), title, artists, album = null, duration = null, artwork = artwork)
    }

    private fun moodOrNull(button: JsonObject, group: MoodGroup): MoodCategory? {
        val browse = button.obj("clickCommand")?.obj("browseEndpoint") ?: return null
        val id = browse.string("browseId")?.takeIf(String::isNotBlank) ?: return null
        val title = button.obj("buttonText")?.runsText()?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val colour = button.obj("solid")?.string("leftStripeColor")?.toLongOrNull()
        return MoodCategory(CollectionRef(YouTubeProvider.ID, id, browse.string("params")), title, group, colour)
    }

    /** A row of an album or playlist. An album's rows name no album and often no artist: its own are used. */
    private fun rowSong(row: JsonObject, album: AlbumCredit?, albumArtists: List<ArtistCredit>, albumArt: Artwork?): CatalogSong? {
        // Positions matter: an album's rows leave the artist column empty and put plays in the next.
        val columns = row.array("flexColumns").orEmpty()
            .map { it.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")?.array("runs") }
        val titleRuns = columns.getOrNull(0) ?: return null
        val title = titleRuns.joinToString("") { it.text() }.trim()
        val videoId = row.obj("playlistItemData")?.string("videoId")
            ?: titleRuns.firstNotNullOfOrNull { it.obj("navigationEndpoint")?.obj("watchEndpoint")?.string("videoId") }
        if (title.isEmpty() || videoId.isNullOrBlank()) return null
        val artists = columns.getOrNull(1)?.splitOnBullets()?.firstOrNull()?.let(YouTubeSearchMapper::artists).orEmpty()
        val length = row.array("fixedColumns")?.firstOrNull()
            ?.obj("musicResponsiveListItemFixedColumnRenderer")?.obj("text")?.runsText()?.trim()
        val own = row.obj("thumbnail")?.largestThumbnail()?.let { Artwork(YouTubeSearchMapper.largeArtworkUrl(it)) }
        return CatalogSong(
            ref = YouTubeProvider.ref(videoId),
            title = title,
            artists = artists.ifEmpty { albumArtists },
            album = album,
            duration = length?.let(YouTubeSearchMapper::parseDuration),
            artwork = own ?: albumArt,
        )
    }

    private fun kindOf(label: String?): CollectionKind? = when (label?.trim()?.lowercase()) {
        "single" -> CollectionKind.SINGLE
        "ep" -> CollectionKind.EP
        "album" -> CollectionKind.ALBUM
        "playlist" -> CollectionKind.PLAYLIST
        else -> null
    }

    private const val SHELF = "musicCarouselShelfRenderer"
    private const val SHELF_HEADER = "musicCarouselShelfBasicHeaderRenderer"
    private const val CARD = "musicTwoRowItemRenderer"
    private const val GRID = "gridRenderer"
    private const val MOOD_BUTTON = "musicNavigationButtonRenderer"
    private const val PAGE_HEADER = "musicResponsiveHeaderRenderer"
    private const val ROW = "musicResponsiveListItemRenderer"

    /** Official videos and uploads of songs: never a podcast episode or other video. */
    private val MUSIC_VIDEOS = setOf("MUSIC_VIDEO_TYPE_OMV", "MUSIC_VIDEO_TYPE_UGC")
}
