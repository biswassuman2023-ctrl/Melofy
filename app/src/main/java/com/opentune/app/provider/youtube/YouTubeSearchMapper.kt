package com.opentune.app.provider.youtube

import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.provider.api.CatalogSong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Maps YouTube Music's raw search responses (InnerTubeX returns them unparsed) to catalogue
 * models. It reads the JSON tree directly, so a field YouTube adds never breaks parsing, and a
 * row it can't understand is skipped instead of failing the whole search.
 *
 * Layout of a song row (`musicResponsiveListItemRenderer`, songs-filtered search):
 * - column 1: the title
 * - column 2: artists, then " • ", album, " • ", "m:ss"; artist and album runs link to their pages
 * - `playlistItemData.videoId`: the song's id; thumbnails come in several sizes
 */
internal object YouTubeSearchMapper {

    fun songs(response: JsonElement, limit: Int): List<CatalogSong> =
        response.findAll(SONG_ROW).asSequence()
            .mapNotNull(::songOrNull)
            .distinctBy { it.ref }
            .take(limit)
            .toList()

    fun suggestions(response: JsonElement): List<String> =
        response.findAll(SUGGESTION)
            .mapNotNull { it.obj("suggestion")?.runsText()?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()

    /** "5:55" or "1:02:03" → duration; anything else → null. */
    fun parseDuration(text: String): Duration? {
        if (!DURATION.matches(text)) return null
        return text.split(':').fold(0L) { total, part -> total * 60 + part.toLong() }.seconds
    }

    private fun songOrNull(row: JsonObject): CatalogSong? {
        val columns = row.array("flexColumns")
            ?.mapNotNull { it.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")?.array("runs") }
            .orEmpty()
        val titleRuns = columns.getOrNull(0) ?: return null
        val title = titleRuns.joinToString("") { it.text() }.trim()
        val videoId = row.obj("playlistItemData")?.string("videoId")
            ?: titleRuns.firstNotNullOfOrNull { it.obj("navigationEndpoint")?.obj("watchEndpoint")?.string("videoId") }
        if (title.isEmpty() || videoId.isNullOrBlank()) return null
        val details = columns.getOrNull(1)?.splitOnBullets().orEmpty()
        return CatalogSong(
            ref = YouTubeProvider.ref(videoId),
            title = title,
            artists = details.firstOrNull()?.let(::artists).orEmpty(),
            album = details.flatten().firstNotNullOfOrNull(::albumOrNull),
            duration = details.lastOrNull()?.joinToString("") { it.text() }?.trim()?.let(::parseDuration),
            artwork = artwork(row),
        )
    }

    /** Artist runs are separated by ", " and " & " runs; linked ones carry their channel id. */
    private fun artists(runs: List<JsonElement>): List<ArtistCredit> = runs.mapNotNull { run ->
        val name = run.text().trim()
        if (name.isEmpty() || name in ARTIST_SEPARATORS) return@mapNotNull null
        val browseId = run.browseIdFor(PAGE_TYPE_ARTIST)
        ArtistCredit(name = name, ref = browseId?.let(YouTubeProvider::ref))
    }

    private fun albumOrNull(run: JsonElement): AlbumCredit? {
        val browseId = run.browseIdFor(PAGE_TYPE_ALBUM) ?: return null
        val title = run.text().trim().takeIf(String::isNotEmpty) ?: return null
        return AlbumCredit(title = title, ref = YouTubeProvider.ref(browseId))
    }

    /** The largest thumbnail offered, asked for at [ARTWORK_SIZE_PX] (see [largeArtworkUrl]). */
    private fun artwork(row: JsonObject): Artwork? =
        row.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.array("thumbnails")
            ?.mapNotNull { it as? JsonObject }
            ?.maxByOrNull { it.string("width")?.toIntOrNull() ?: 0 }
            ?.string("url")?.takeIf(String::isNotBlank)
            ?.let { Artwork(largeArtworkUrl(it)) }

    /**
     * Search results only list 60 and 120 px thumbnails. YouTube's image hosts render the size
     * named in the URL's `=w<W>-h<H>` suffix, so that suffix is rewritten to [ARTWORK_SIZE_PX]
     * (the size YouTube Music uses for large artwork; checked on 2026-12-08: 544×544 JPEG served).
     * Other URLs are returned unchanged.
     */
    fun largeArtworkUrl(url: String): String {
        val host = url.substringAfter("://", "").substringBefore('/')
        if (ARTWORK_HOSTS.none { host == it || host.endsWith(".$it") }) return url
        return ARTWORK_SIZE.replace(url, "=w$ARTWORK_SIZE_PX-h$ARTWORK_SIZE_PX")
    }

    private fun JsonArray.splitOnBullets(): List<List<JsonElement>> {
        val groups = mutableListOf(mutableListOf<JsonElement>())
        forEach { run -> if (run.text().trim() == BULLET) groups += mutableListOf<JsonElement>() else groups.last() += run }
        return groups.filter { it.isNotEmpty() }
    }

    private fun JsonElement.browseIdFor(pageType: String): String? {
        val browse = obj("navigationEndpoint")?.obj("browseEndpoint") ?: return null
        val type = browse.obj("browseEndpointContextSupportedConfigs")
            ?.obj("browseEndpointContextMusicConfig")?.string("pageType")
        return browse.string("browseId")?.takeIf { type == pageType && it.isNotBlank() }
    }

    private fun JsonObject.runsText(): String? = array("runs")?.joinToString("") { it.text() }
    private fun JsonElement.text(): String = (this as? JsonObject)?.string("text").orEmpty()

    /** Every object stored under [key] anywhere in the tree, in document order. */
    private fun JsonElement.findAll(key: String): List<JsonObject> {
        val found = mutableListOf<JsonObject>()
        fun walk(element: JsonElement) {
            when (element) {
                is JsonObject -> element.forEach { (name, value) ->
                    if (name == key && value is JsonObject) found += value else walk(value)
                }
                is JsonArray -> element.forEach(::walk)
                else -> Unit
            }
        }
        walk(this)
        return found
    }

    private const val SONG_ROW = "musicResponsiveListItemRenderer"
    private const val SUGGESTION = "searchSuggestionRenderer"
    private const val PAGE_TYPE_ARTIST = "MUSIC_PAGE_TYPE_ARTIST"
    private const val PAGE_TYPE_ALBUM = "MUSIC_PAGE_TYPE_ALBUM"
    private const val BULLET = "•"
    private val ARTIST_SEPARATORS = setOf(",", "&")
    private val DURATION = Regex("""\d{1,2}(:\d{2}){1,2}""")
    private const val ARTWORK_SIZE_PX = 544
    private val ARTWORK_SIZE = Regex("""=w\d+-h\d+""")
    private val ARTWORK_HOSTS = listOf("googleusercontent.com", "ggpht.com")
}

private fun JsonElement.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject
private fun JsonElement.array(key: String): JsonArray? = (this as? JsonObject)?.get(key) as? JsonArray
private fun JsonElement.string(key: String): String? =
    ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content
