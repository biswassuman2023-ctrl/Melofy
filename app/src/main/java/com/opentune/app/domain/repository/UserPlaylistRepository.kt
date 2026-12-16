package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.PlaylistContents
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.RemovedPlaylistSong
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.UserPlaylist
import kotlinx.coroutines.flow.Flow

/**
 * The playlists the user made. A song is in a playlist at most once. Names are trimmed and checked
 * with [UserPlaylist.validName]; two playlists may share one. Changing a playlist that is gone
 * fails with `NotFound`.
 */
interface UserPlaylistRepository {

    /** The most recently changed first; ends after a failure. Collect again to retry. */
    fun playlists(): Flow<AppResult<List<UserPlaylist>>>

    /** The playlist with its songs; null once it is deleted. Ends after a failure. */
    fun playlist(id: PlaylistId): Flow<AppResult<PlaylistContents?>>

    /** Makes a playlist, with [firstSong] in it if given. */
    suspend fun create(name: String, firstSong: SongDetails? = null): AppResult<PlaylistId>

    suspend fun rename(id: PlaylistId, name: String): AppResult<Unit>

    suspend fun delete(id: PlaylistId): AppResult<Unit>

    /** Adds the song at the end. False when it was already there, and nothing changes. */
    suspend fun add(id: PlaylistId, song: SongDetails): AppResult<Boolean>

    /** What was removed, or null when the song wasn't in the playlist. */
    suspend fun remove(id: PlaylistId, songId: SongId): AppResult<RemovedPlaylistSong?>

    /** Undoes [remove]: the song is back in its place, with the time it was first added. */
    suspend fun restore(removed: RemovedPlaylistSong): AppResult<Unit>

    /** Puts [songId] right after [after], or first when that is null. */
    suspend fun move(id: PlaylistId, songId: SongId, after: SongId?): AppResult<Unit>
}
