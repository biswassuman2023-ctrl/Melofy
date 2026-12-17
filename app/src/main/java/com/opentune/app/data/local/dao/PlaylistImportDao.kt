package com.opentune.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.opentune.app.data.local.entity.PlaylistImportEntity
import com.opentune.app.data.local.entity.PlaylistImportSongEntity

@Dao
abstract class PlaylistImportDao {

    @Query("SELECT * FROM playlist_import ORDER BY created_at, import_id")
    abstract suspend fun all(): List<PlaylistImportEntity>

    @Query("SELECT * FROM playlist_import_song ORDER BY import_id, position")
    abstract suspend fun songs(): List<PlaylistImportSongEntity>

    @Query("SELECT * FROM playlist_import WHERE import_id = :id")
    abstract suspend fun find(id: String): PlaylistImportEntity?

    /** The next song of an import to look for. */
    @Query("SELECT * FROM playlist_import_song WHERE import_id = :id AND state = 'WAITING' ORDER BY position LIMIT 1")
    abstract suspend fun next(id: String): PlaylistImportSongEntity?

    @Insert
    abstract suspend fun insert(import: PlaylistImportEntity)

    @Insert
    abstract suspend fun insert(songs: List<PlaylistImportSongEntity>)

    @Query("UPDATE playlist_import SET playlist_id = :playlistId WHERE import_id = :id")
    abstract suspend fun setPlaylist(id: String, playlistId: String)

    @Query("UPDATE playlist_import_song SET state = :state WHERE import_id = :id AND position = :position")
    abstract suspend fun setState(id: String, position: Int, state: String)

    @Query("UPDATE playlist_import_song SET state = 'WAITING' WHERE import_id = :id AND state = 'NOT_FOUND'")
    abstract suspend fun lookAgain(id: String)

    @Query("DELETE FROM playlist_import WHERE import_id = :id")
    abstract suspend fun delete(id: String)
}
