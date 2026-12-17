package com.opentune.app.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.opentune.app.data.local.entity.DownloadEntity
import com.opentune.app.data.local.entity.DownloadOwnerEntity
import com.opentune.app.data.local.entity.SongEntity
import com.opentune.app.data.local.entity.SongIdentityEntity

data class DownloadRow(
    @Embedded val download: DownloadEntity,
    @Embedded(prefix = "song_") val song: SongEntity,
)

@Dao
abstract class DownloadDao {

    /** In the order they were asked for. */
    @Query(
        "SELECT download.*, song.song_id AS song_song_id, song.updated_at AS song_updated_at, song.title AS song_title, song.artist AS song_artist, song.album AS song_album, " +
            "song.artwork_url AS song_artwork_url, song.duration_ms AS song_duration_ms, song.isrc AS song_isrc " +
            "FROM download JOIN song USING (song_id) ORDER BY requested_at, song_id",
    )
    abstract suspend fun rows(): List<DownloadRow>

    @Query("SELECT * FROM song_identity WHERE song_id IN (SELECT song_id FROM download)")
    abstract suspend fun refs(): List<SongIdentityEntity>

    @Query("SELECT * FROM song_identity WHERE song_id = :songId")
    abstract suspend fun refsOf(songId: String): List<SongIdentityEntity>

    @Query("SELECT * FROM song_identity WHERE song_id IN (SELECT song_id FROM favourite)")
    abstract suspend fun favouriteRefs(): List<SongIdentityEntity>

    @Query("SELECT * FROM song_identity WHERE song_id IN (SELECT song_id FROM playlist_song WHERE playlist_id = :playlistId)")
    abstract suspend fun playlistRefs(playlistId: String): List<SongIdentityEntity>

    @Query("SELECT * FROM download WHERE song_id = :songId")
    abstract suspend fun find(songId: String): DownloadEntity?

    @Query("SELECT * FROM download")
    abstract suspend fun all(): List<DownloadEntity>

    @Query("SELECT * FROM download WHERE state = 'WAITING' ORDER BY requested_at, song_id")
    abstract suspend fun waiting(): List<DownloadEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(download: DownloadEntity): Long

    /** Returns 0 when nobody wants the song any more. */
    @Query("UPDATE download SET state = 'DONE', problem = NULL, file_name = :fileName, bytes = :bytes WHERE song_id = :songId AND state = 'WAITING'")
    abstract suspend fun finish(songId: String, fileName: String, bytes: Long): Int

    @Query("UPDATE download SET state = 'FAILED', problem = :problem WHERE song_id = :songId AND state = 'WAITING'")
    abstract suspend fun fail(songId: String, problem: String)

    /** Waiting again, at the end of the line. */
    @Query("UPDATE download SET state = 'WAITING', problem = NULL, file_name = NULL, bytes = NULL, requested_at = :at WHERE song_id = :songId")
    abstract suspend fun askAgain(songId: String, at: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(owner: DownloadOwnerEntity)

    @Query("SELECT DISTINCT owner FROM download_owner")
    abstract suspend fun owners(): List<String>

    @Query("SELECT song_id FROM download_owner WHERE owner = :owner")
    abstract suspend fun ownedBy(owner: String): List<String>

    @Query("DELETE FROM download_owner WHERE owner = :owner")
    abstract suspend fun release(owner: String)

    @Query("DELETE FROM download_owner WHERE owner = :owner AND song_id = :songId")
    abstract suspend fun release(owner: String, songId: String)

    /** For a song that a kept list still wants but the user took off the phone. */
    @Query("UPDATE download SET state = 'LEFT_OUT', problem = NULL, file_name = NULL, bytes = NULL WHERE song_id = :songId")
    abstract suspend fun leaveOut(songId: String)

    @Query("DELETE FROM download_owner")
    abstract suspend fun releaseAll()

    /** Downloads nothing wants any more. Their files are deleted once the change is saved. */
    @Query("DELETE FROM download WHERE song_id NOT IN (SELECT song_id FROM download_owner)")
    abstract suspend fun deleteUnwanted(): Int

    @Query("SELECT song_id FROM favourite")
    abstract suspend fun favouriteSongs(): List<String>

    @Query("SELECT song_id FROM playlist_song WHERE playlist_id = :playlistId ORDER BY position")
    abstract suspend fun playlistSongs(playlistId: String): List<String>
}
