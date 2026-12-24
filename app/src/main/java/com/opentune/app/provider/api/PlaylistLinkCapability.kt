package com.opentune.app.provider.api

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.LinkProblem

/**
 * Optional: a catalogue whose playlists can be opened from a link the user has. Only what anybody
 * with the link may open: nobody is signed in.
 */
interface PlaylistLinkCapability {

    /** What the link in [text] leads to. Asks nobody. */
    fun readLink(text: String): LinkReading

    /**
     * One page of the playlist, its songs in order: the first when [next] is null, else the one the
     * page before pointed to. `NotFound` when nobody but its owner can open it, or it isn't there.
     */
    suspend fun playlistPage(playlistId: String, next: String?): AppResult<LinkedPage>
}

sealed interface LinkReading {
    data class Playlist(val id: String) : LinkReading
    data class Refused(val problem: LinkProblem) : LinkReading
}

data class LinkedPage(
    /** Only on the first page. */
    val head: LinkedHead?,
    val tracks: List<LinkedTrack>,
    /** Where the next page is; null on the last. */
    val next: String?,
)

data class LinkedHead(val title: String, val owner: String?, val artworkUrl: String?, val songCount: Int?)

/** A row of the playlist. [song] is null when the source names it but can't play it. */
data class LinkedTrack(val title: String, val artist: String?, val artworkUrl: String?, val song: CatalogSong?)
