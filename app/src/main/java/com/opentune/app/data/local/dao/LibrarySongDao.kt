package com.opentune.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.opentune.app.data.local.entity.SongEntity
import com.opentune.app.data.local.entity.SongIdentityEntity

/** The `song` rows the library's tables point at. */
@Dao
abstract class LibrarySongDao {

    @Query("SELECT * FROM song WHERE song_id = :songId")
    abstract suspend fun find(songId: String): SongEntity?

    @Upsert
    abstract suspend fun save(song: SongEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM song_identity WHERE song_id = :songId)")
    abstract suspend fun isKnown(songId: String): Boolean

    @Query("SELECT * FROM song_identity WHERE song_id IN (SELECT song_id FROM favourite)")
    abstract suspend fun favouriteRefs(): List<SongIdentityEntity>

    @Query("SELECT * FROM song_identity WHERE song_id IN (SELECT song_id FROM play_history)")
    abstract suspend fun historyRefs(): List<SongIdentityEntity>

    @Query("SELECT * FROM song_identity WHERE song_id IN (SELECT song_id FROM playlist_song WHERE playlist_id = :playlistId)")
    abstract suspend fun playlistRefs(playlistId: String): List<SongIdentityEntity>

    /** The songs the user chose to keep: favourites and playlists, not songs known only from history. */
    @Query(
        "SELECT * FROM song WHERE song_id IN (SELECT song_id FROM favourite UNION SELECT song_id FROM playlist_song) " +
            "ORDER BY song_id",
    )
    abstract suspend fun kept(): List<SongEntity>

    @Query(
        "SELECT * FROM song_identity WHERE song_id IN " +
            "(SELECT song_id FROM favourite UNION SELECT song_id FROM playlist_song) ORDER BY song_id, provider_id, external_id",
    )
    abstract suspend fun keptRefs(): List<SongIdentityEntity>

    /** Songs no favourite, playlist, history entry, download or library set aside uses any more. Never touches `song_identity`. */
    @Query(
        "DELETE FROM song WHERE song_id NOT IN (SELECT song_id FROM favourite) " +
            "AND song_id NOT IN (SELECT song_id FROM playlist_song) " +
            "AND song_id NOT IN (SELECT song_id FROM play_history) " +
            "AND song_id NOT IN (SELECT song_id FROM download) " +
            "AND song_id NOT IN (SELECT song_id FROM aside_favourite) " +
            "AND song_id NOT IN (SELECT song_id FROM aside_playlist_song) " +
            "AND song_id NOT IN (SELECT song_id FROM aside_play)",
    )
    abstract suspend fun deleteUnused(): Int
}
