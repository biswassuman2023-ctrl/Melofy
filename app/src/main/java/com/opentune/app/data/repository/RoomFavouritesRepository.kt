package com.opentune.app.data.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.entity.FavouriteEntity
import com.opentune.app.domain.model.FavouriteSong
import com.opentune.app.domain.model.RemovedFavourite
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.FavouritesRepository
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged

class RoomFavouritesRepository @Inject constructor(private val store: LibraryStore) : FavouritesRepository {

    private val favourites = store.database.favouriteDao()
    private val songs = store.database.librarySongDao()

    override fun favourites(): Flow<AppResult<List<FavouriteSong>>> = store.observe("favourite", "song", "play_history") {
        val refs = songs.favouriteRefs().refsBySong()
        favourites.rows().mapNotNull { row ->
            row.song.toSong(refs)?.let { FavouriteSong(it, Instant.ofEpochMilli(row.addedAt), row.playCount) }
        }
    }

    override fun isFavourite(songId: SongId): Flow<Boolean> =
        favourites.observe(songId.value).distinctUntilChanged().catch { if (it !is Exception) throw it }

    override suspend fun add(song: SongDetails): AppResult<Unit> = insert(song, store.now())

    override suspend fun restore(removed: RemovedFavourite): AppResult<Unit> =
        insert(removed.details, removed.addedAt.toEpochMilli())

    private suspend fun insert(song: SongDetails, addedAt: Long): AppResult<Unit> = store.change {
        store.saveSong(song)
        favourites.insert(FavouriteEntity(song.id.value, addedAt))
    }

    override suspend fun remove(songId: SongId): AppResult<RemovedFavourite?> = store.change {
        val favourite = favourites.find(songId.value)
        val song = songs.find(songId.value)
        favourites.delete(songId.value)
        if (favourite == null || song == null) null else RemovedFavourite(song.toDetails(), Instant.ofEpochMilli(favourite.addedAt))
    }
}
