package com.opentune.app.data.browse

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.map
import com.opentune.app.domain.model.AlbumOrder
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.OWN_SERVER
import com.opentune.app.domain.model.ServerAlbum
import com.opentune.app.domain.model.ServerAlbumPage
import com.opentune.app.domain.model.ServerArtist
import com.opentune.app.domain.model.ServerArtistPage
import com.opentune.app.domain.model.ServerFolder
import com.opentune.app.domain.model.ServerPart
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.repository.MusicServerRepository
import com.opentune.app.domain.repository.ServerLibraryRepository
import com.opentune.app.domain.repository.SongIdentityRepository
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.provider.api.LibraryBrowseCapability
import com.opentune.app.provider.registry.ProviderRegistry
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withTimeoutOrNull

/** Looks through the source that can be ([LibraryBrowseCapability]: the user's own server) and gives its songs their Melofy ids. */
class OwnServerLibraryRepository @Inject constructor(
    private val registry: ProviderRegistry,
    private val identity: SongIdentityRepository,
    servers: MusicServerRepository,
) : ServerLibraryRepository {

    override val server: Flow<MusicServer?> = combine(servers.server, registry.providers) { server, sources ->
        server?.takeIf { sources.any { it.info.id == OWN_SERVER && it.setting.enabled } }
    }.distinctUntilChanged()

    override suspend fun folders(): AppResult<List<ServerFolder>> = asked { it.folders() }

    override suspend fun albums(folder: String?, order: AlbumOrder, after: Int): AppResult<ServerPart<ServerAlbum>> =
        asked { it.albums(folder, order, after, PART) }.map { ServerPart(it, it.size >= PART) }

    override suspend fun artists(folder: String?): AppResult<List<ServerArtist>> = asked { it.artists(folder) }

    override suspend fun songs(folder: String?, after: Int): AppResult<ServerPart<Song>> =
        asked { it.songs(folder, after, PART) }.withIds().let { songs -> songs.map { ServerPart(it, it.size >= PART) } }

    override suspend fun artist(id: String): AppResult<ServerArtistPage> = asked { it.artist(id) }

    override suspend fun album(id: String): AppResult<ServerAlbumPage> = when (val album = asked { it.album(id) }) {
        is AppResult.Failure -> album
        is AppResult.Success -> AppResult.Success(album.value.second).withIds().map { ServerAlbumPage(album.value.first, it) }
    }

    private suspend fun AppResult<List<CatalogSong>>.withIds(): AppResult<List<Song>> = when (this) {
        is AppResult.Failure -> this
        is AppResult.Success -> {
            val ids = if (value.isEmpty()) emptyMap() else identity.songIdsFor(value.map { it.ref })
            AppResult.Success(value.map { it.toSong(ids.getValue(it.ref)) })
        }
    }

    private suspend fun <T> asked(call: suspend (LibraryBrowseCapability) -> AppResult<T>): AppResult<T> {
        val source = registry.enabledProvidersWith<LibraryBrowseCapability>().firstOrNull() ?: return AppResult.Failure(AppError.NotFound)
        return withTimeoutOrNull(TIMEOUT) { call(source) } ?: AppResult.Failure(AppError.Network)
    }

    private companion object {
        /** How many albums or songs are asked for at once. */
        const val PART = 100
        val TIMEOUT = 20.seconds
    }
}
