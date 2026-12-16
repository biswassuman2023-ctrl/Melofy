package com.opentune.app.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.opentune.app.data.local.entity.FavouriteEntity
import com.opentune.app.data.local.entity.SongEntity
import kotlinx.coroutines.flow.Flow

data class FavouriteRow(
    @Embedded val song: SongEntity,
    @ColumnInfo(name = "added_at") val addedAt: Long,
    @ColumnInfo(name = "play_count") val playCount: Int,
)

@Dao
abstract class FavouriteDao {

    @Query(
        "SELECT song.*, favourite.added_at, COALESCE(play_history.play_count, 0) AS play_count " +
            "FROM favourite JOIN song USING (song_id) LEFT JOIN play_history USING (song_id) " +
            "ORDER BY favourite.added_at DESC, song.song_id",
    )
    abstract suspend fun rows(): List<FavouriteRow>

    @Query("SELECT EXISTS(SELECT 1 FROM favourite WHERE song_id = :songId)")
    abstract fun observe(songId: String): Flow<Boolean>

    @Query("SELECT * FROM favourite ORDER BY added_at, song_id")
    abstract suspend fun all(): List<FavouriteEntity>

    @Query("SELECT * FROM favourite WHERE song_id = :songId")
    abstract suspend fun find(songId: String): FavouriteEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(favourite: FavouriteEntity)

    @Query("DELETE FROM favourite WHERE song_id = :songId")
    abstract suspend fun delete(songId: String)
}
