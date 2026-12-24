package com.opentune.app.provider.api

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AlbumOrder
import com.opentune.app.domain.model.ServerAlbum
import com.opentune.app.domain.model.ServerArtist
import com.opentune.app.domain.model.ServerArtistPage
import com.opentune.app.domain.model.ServerFolder

/**
 * Optional: a source that is somebody's own collection and can be looked through as a whole. Each
 * call is one request. Lists come in parts of [count] from [offset]; fewer than asked for is the end.
 */
interface LibraryBrowseCapability {
    suspend fun folders(): AppResult<List<ServerFolder>>
    suspend fun albums(folder: String?, order: AlbumOrder, offset: Int, count: Int): AppResult<List<ServerAlbum>>
    suspend fun artists(folder: String?): AppResult<List<ServerArtist>>
    suspend fun songs(folder: String?, offset: Int, count: Int): AppResult<List<CatalogSong>>
    suspend fun artist(id: String): AppResult<ServerArtistPage>
    suspend fun album(id: String): AppResult<Pair<ServerAlbum, List<CatalogSong>>>
}
