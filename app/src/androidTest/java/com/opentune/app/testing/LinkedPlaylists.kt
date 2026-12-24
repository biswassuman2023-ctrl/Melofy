package com.opentune.app.testing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SearchType
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.provider.api.LinkedHead
import com.opentune.app.provider.api.LinkedPage
import com.opentune.app.provider.api.LinkedTrack
import com.opentune.app.provider.api.PlaylistLinkCapability
import com.opentune.app.provider.youtube.YouTubePlaylistLinks
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/**
 * YouTube Music's playlists without YouTube: a hundred songs a page, as it answers. It has YouTube's id
 * and name and reads links with the same code, and it contacts nothing.
 */
class LinkedPlaylists : CatalogProvider, PlaylistLinkCapability {
    override val id = ProviderId("youtube")
    override val displayName = "YouTube Music"

    @Volatile var tracks: List<LinkedTrack> = emptyList()
    @Volatile var head = LinkedHead("Night Drive", "Mere", artworkUrl = null, songCount = null)

    /** What the page with this number (from 1) answers instead; null is a page as usual. */
    @Volatile var trouble: (Int) -> AppError? = { null }

    /** How long each page takes. */
    @Volatile var wait = 0L

    /** The number of every page asked for. */
    val asked = CopyOnWriteArrayList<Int>()

    override fun readLink(text: String) = YouTubePlaylistLinks.read(text)

    override suspend fun playlistPage(playlistId: String, next: String?): AppResult<LinkedPage> {
        val page = next?.removePrefix("page:")?.toInt() ?: 1
        asked += page
        if (wait > 0) delay(wait)
        trouble(page)?.let { return AppResult.Failure(it) }
        val from = (page - 1) * PAGE
        val more = from + PAGE < tracks.size
        return AppResult.Success(
            LinkedPage(head.copy(songCount = head.songCount ?: tracks.size).takeIf { page == 1 }, tracks.drop(from).take(PAGE), if (more) "page:${page + 1}" else null),
        )
    }

    override suspend fun checkHealth(): ProviderHealth = ProviderHealth.Available
    override suspend fun search(query: String, types: Set<SearchType>, limit: Int) = AppResult.Success(CatalogSearchPage())

    companion object {
        const val PAGE = 100
        const val LINK = "https://music.youtube.com/playlist?list=PLmelofyTestPlaylist0001&si=x"

        fun track(number: Int, title: String = "Song $number", artist: String = "Artist ${number % 7}", cover: String? = null) = LinkedTrack(
            title, artist, cover,
            CatalogSong(
                ref = ProviderRef(ProviderId("youtube"), "video%06d".format(number)),
                title = title,
                artists = listOf(ArtistCredit(artist)),
                album = null,
                duration = (120 + number % 200).seconds,
                artwork = cover?.let(::Artwork),
            ),
        )

        fun unavailable(title: String) = LinkedTrack(title, "Gone", null, song = null)
    }
}
