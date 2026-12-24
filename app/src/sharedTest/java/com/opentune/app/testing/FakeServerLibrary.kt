package com.opentune.app.testing

import com.opentune.app.core.common.result.AppError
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
import com.opentune.app.domain.repository.ServerLibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow

/** A server with nothing on it, or none at all. Tests override what they need. */
open class FakeServerLibrary(server: MusicServer? = null) : ServerLibraryRepository {
    override val server = MutableStateFlow(server)
    override suspend fun folders(): AppResult<List<ServerFolder>> = AppResult.Success(emptyList())
    override suspend fun albums(folder: String?, order: AlbumOrder, after: Int): AppResult<ServerPart<ServerAlbum>> = AppResult.Success(ServerPart(emptyList(), false))
    override suspend fun artists(folder: String?): AppResult<List<ServerArtist>> = AppResult.Success(emptyList())
    override suspend fun songs(folder: String?, after: Int): AppResult<ServerPart<Song>> = AppResult.Success(ServerPart(emptyList(), false))
    override suspend fun artist(id: String): AppResult<ServerArtistPage> = AppResult.Failure(AppError.NotFound)
    override suspend fun album(id: String): AppResult<ServerAlbumPage> = AppResult.Failure(AppError.NotFound)
}
