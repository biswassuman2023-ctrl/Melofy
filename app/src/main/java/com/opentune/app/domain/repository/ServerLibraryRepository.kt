package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AlbumOrder
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.ServerAlbum
import com.opentune.app.domain.model.ServerAlbumPage
import com.opentune.app.domain.model.ServerArtist
import com.opentune.app.domain.model.ServerArtistPage
import com.opentune.app.domain.model.ServerFolder
import com.opentune.app.domain.model.ServerPart
import com.opentune.app.domain.model.Song
import kotlinx.coroutines.flow.Flow

/**
 * The music on the user's own server, to look through. Every call asks the server, because the user
 * opened that page; nothing is kept and nothing plays. `Network` means the server can't be reached.
 */
interface ServerLibraryRepository {
    /** The server that can be looked through; null while none is connected or it is turned off for search. */
    val server: Flow<MusicServer?>

    suspend fun folders(): AppResult<List<ServerFolder>>
    suspend fun albums(folder: String?, order: AlbumOrder, after: Int): AppResult<ServerPart<ServerAlbum>>

    /** All of them: servers don't give artists in parts. */
    suspend fun artists(folder: String?): AppResult<List<ServerArtist>>
    suspend fun songs(folder: String?, after: Int): AppResult<ServerPart<Song>>
    suspend fun artist(id: String): AppResult<ServerArtistPage>
    suspend fun album(id: String): AppResult<ServerAlbumPage>
}
