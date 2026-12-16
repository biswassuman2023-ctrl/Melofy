package com.opentune.app.data.repository

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.entity.PlaylistEntity
import com.opentune.app.data.local.entity.PlaylistSongEntity
import com.opentune.app.domain.model.CoverOf
import com.opentune.app.domain.model.PlaylistContents
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.RemovedPlaylistSong
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.UserPlaylist
import com.opentune.app.domain.model.cover
import com.opentune.app.domain.repository.UserPlaylistRepository
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class RoomUserPlaylistRepository @Inject constructor(private val store: LibraryStore) : UserPlaylistRepository {

    private val playlists = store.database.playlistDao()
    private val songs = store.database.librarySongDao()

    override fun playlists(): Flow<AppResult<List<UserPlaylist>>> = store.observe("playlist", "playlist_song", "song") {
        val covers = playlists.covers(UserPlaylist.COVERS).groupBy({ it.playlistId }, { CoverOf(it.artworkUrl, it.name) })
        playlists.rows().map { it.playlist.toDomain(it.songCount, covers[it.playlist.playlistId].orEmpty()) }
    }

    override fun playlist(id: PlaylistId): Flow<AppResult<PlaylistContents?>> =
        store.observe("playlist", "playlist_song", "song") {
            playlists.find(id.value)?.let { playlist ->
                val refs = songs.playlistRefs(id.value).refsBySong()
                val contents = playlists.songs(id.value).mapNotNull { it.toSong(refs) }
                PlaylistContents(playlist.toDomain(contents.size, contents.take(UserPlaylist.COVERS).map { it.cover() }), contents)
            }
        }

    override suspend fun create(name: String, firstSong: SongDetails?): AppResult<PlaylistId> {
        val valid = UserPlaylist.validName(name) ?: return badName()
        return store.change {
            val now = store.now()
            val id = UUID.randomUUID().toString()
            playlists.insert(PlaylistEntity(id, valid, createdAt = now, updatedAt = now))
            firstSong?.let {
                store.saveSong(it)
                playlists.insert(listOf(PlaylistSongEntity(id, it.id.value, position = 0, addedAt = now)))
            }
            PlaylistId(id)
        }
    }

    override suspend fun rename(id: PlaylistId, name: String): AppResult<Unit> {
        val valid = UserPlaylist.validName(name) ?: return badName()
        return store.change { playlists.update(existing(id).copy(name = valid, updatedAt = store.now())) }
    }

    override suspend fun delete(id: PlaylistId): AppResult<Unit> = store.change {
        if (playlists.delete(id.value) == 0) throw NotInLibrary()
    }

    override suspend fun add(id: PlaylistId, song: SongDetails): AppResult<Boolean> = store.change {
        existing(id)
        if (playlists.place(id.value, song.id.value) != null) return@change false
        store.saveSong(song)
        val now = store.now()
        playlists.insert(listOf(PlaylistSongEntity(id.value, song.id.value, playlists.count(id.value), now)))
        playlists.touch(id.value, now)
        true
    }

    override suspend fun remove(id: PlaylistId, songId: SongId): AppResult<RemovedPlaylistSong?> = store.change {
        val place = playlists.place(id.value, songId.value) ?: return@change null
        val song = songs.find(songId.value) ?: return@change null
        playlists.deleteSong(id.value, songId.value)
        playlists.shift(id.value, place.position + 1, Int.MAX_VALUE, by = -1)
        playlists.touch(id.value, store.now())
        RemovedPlaylistSong(id, song.toDetails(), place.position, Instant.ofEpochMilli(place.addedAt))
    }

    override suspend fun restore(removed: RemovedPlaylistSong): AppResult<Unit> = store.change {
        val id = removed.playlist.value
        val songId = removed.details.id.value
        existing(removed.playlist)
        if (playlists.place(id, songId) != null) return@change // added again meanwhile
        store.saveSong(removed.details)
        val position = removed.position.coerceIn(0, playlists.count(id))
        playlists.shift(id, position, Int.MAX_VALUE, by = 1)
        playlists.insert(listOf(PlaylistSongEntity(id, songId, position, removed.addedAt.toEpochMilli())))
        playlists.touch(id, store.now())
    }

    override suspend fun move(id: PlaylistId, songId: SongId, after: SongId?): AppResult<Unit> = store.change {
        val from = (playlists.place(id.value, songId.value) ?: throw NotInLibrary()).position
        val anchor = after?.let { (playlists.place(id.value, it.value) ?: throw NotInLibrary()).position } ?: -1
        if (anchor == from) throw NotInLibrary() // after itself
        val to = if (anchor < from) anchor + 1 else anchor
        if (to == from) return@change
        if (to < from) playlists.shift(id.value, to, from - 1, by = 1) else playlists.shift(id.value, from + 1, to, by = -1)
        playlists.setPosition(id.value, songId.value, to)
        playlists.touch(id.value, store.now())
    }

    private suspend fun existing(id: PlaylistId): PlaylistEntity = playlists.find(id.value) ?: throw NotInLibrary()

    private fun badName() = AppResult.Failure(AppError.Unexpected("Not a playlist name"))

    private fun PlaylistEntity.toDomain(songCount: Int, covers: List<CoverOf>) = UserPlaylist(
        id = PlaylistId(playlistId),
        name = name,
        songCount = songCount,
        covers = covers,
        createdAt = Instant.ofEpochMilli(createdAt),
        updatedAt = Instant.ofEpochMilli(updatedAt),
    )
}
