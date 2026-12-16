package com.opentune.app.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Upsert
import com.opentune.app.data.local.entity.PlayHistoryEntity
import com.opentune.app.data.local.entity.SongEntity

data class PlayedRow(
    @Embedded val song: SongEntity,
    @ColumnInfo(name = "last_played_at") val lastPlayedAt: Long,
    @ColumnInfo(name = "play_count") val playCount: Int,
)

@Dao
abstract class PlayHistoryDao {

    @Query(
        "SELECT song.*, play_history.last_played_at, play_history.play_count FROM play_history " +
            "JOIN song USING (song_id) ORDER BY play_history.last_played_at DESC, song.song_id LIMIT :limit",
    )
    abstract suspend fun rows(limit: Int): List<PlayedRow>

    @Query("SELECT * FROM play_history WHERE song_id = :songId")
    abstract suspend fun find(songId: String): PlayHistoryEntity?

    @Upsert
    abstract suspend fun save(play: PlayHistoryEntity)

    /** Keeps the newest [keep]. */
    @Query(
        "DELETE FROM play_history WHERE song_id NOT IN " +
            "(SELECT song_id FROM play_history ORDER BY last_played_at DESC, song_id LIMIT :keep)",
    )
    abstract suspend fun trim(keep: Int)

    @Query("DELETE FROM play_history WHERE song_id = :songId")
    abstract suspend fun delete(songId: String)

    @Query("DELETE FROM play_history")
    abstract suspend fun clear()
}
