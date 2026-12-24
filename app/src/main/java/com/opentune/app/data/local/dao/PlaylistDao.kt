package com.opentune.app.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.opentune.app.data.local.entity.PlaylistEntity
import com.opentune.app.data.local.entity.PlaylistSongEntity
import com.opentune.app.data.local.entity.SongEntity

data class PlaylistRow(
    @Embedded val playlist: PlaylistEntity,
    @ColumnInfo(name = "song_count") val songCount: Int,
)

data class PlaylistCoverRow(
    @ColumnInfo(name = "playlist_id") val playlistId: String,
    @ColumnInfo(name = "artwork_url") val artworkUrl: String?,
    @ColumnInfo(name = "name") val name: String,
)

/** Positions always run from 0 without gaps; whoever changes a playlist keeps it so, in one transaction. */
@Dao
abstract class PlaylistDao {

    @Query(
        "SELECT playlist.*, (SELECT COUNT(*) FROM playlist_song WHERE playlist_song.playlist_id = playlist.playlist_id) " +
            "AS song_count FROM playlist ORDER BY updated_at DESC, playlist_id",
    )
    abstract suspend fun rows(): List<PlaylistRow>

    @Query("SELECT * FROM playlist ORDER BY created_at, playlist_id")
    abstract suspend fun all(): List<PlaylistEntity>

    /** The first [count] songs' pictures of every playlist, in order. */
    @Query(
        "SELECT playlist_song.playlist_id, song.artwork_url, COALESCE(song.artist, song.title) AS name FROM playlist_song " +
            "JOIN song USING (song_id) WHERE position < :count ORDER BY playlist_id, position",
    )
    abstract suspend fun covers(count: Int): List<PlaylistCoverRow>

    @Query("SELECT * FROM playlist WHERE playlist_id = :id")
    abstract suspend fun find(id: String): PlaylistEntity?

    @Query(
        "SELECT song.* FROM playlist_song JOIN song USING (song_id) " +
            "WHERE playlist_song.playlist_id = :id ORDER BY playlist_song.position",
    )
    abstract suspend fun songs(id: String): List<SongEntity>

    @Query("SELECT * FROM playlist_song ORDER BY playlist_id, position")
    abstract suspend fun allPlaces(): List<PlaylistSongEntity>

    @Query("SELECT * FROM playlist_song WHERE playlist_id = :id AND song_id = :songId")
    abstract suspend fun place(id: String, songId: String): PlaylistSongEntity?

    @Query("SELECT * FROM playlist_song WHERE playlist_id = :id ORDER BY position")
    abstract suspend fun places(id: String): List<PlaylistSongEntity>

    @Query("SELECT COUNT(*) FROM playlist_song WHERE playlist_id = :id")
    abstract suspend fun count(id: String): Int

    /** Returns -1 when there already is one with this id. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(playlist: PlaylistEntity): Long

    @Update
    abstract suspend fun update(playlist: PlaylistEntity)

    @Query("UPDATE playlist SET updated_at = :at WHERE playlist_id = :id")
    abstract suspend fun touch(id: String, at: Long)

    @Query("DELETE FROM playlist WHERE playlist_id = :id")
    abstract suspend fun delete(id: String): Int

    @Insert
    abstract suspend fun insert(songs: List<PlaylistSongEntity>)

    @Query("DELETE FROM playlist_song WHERE playlist_id = :id AND song_id = :songId")
    abstract suspend fun deleteSong(id: String, songId: String)

    /** Moves every song from [from] to [to] (both included) by [by] places. */
    @Query("UPDATE playlist_song SET position = position + :by WHERE playlist_id = :id AND position BETWEEN :from AND :to")
    abstract suspend fun shift(id: String, from: Int, to: Int, by: Int)

    @Query("UPDATE playlist_song SET position = :position WHERE playlist_id = :id AND song_id = :songId")
    abstract suspend fun setPosition(id: String, songId: String, position: Int)
}
