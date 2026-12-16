package com.opentune.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.opentune.app.data.local.entity.LyricsEntity
import com.opentune.app.data.local.entity.LyricsOffsetEntity
import kotlinx.coroutines.flow.Flow

@Dao
abstract class LyricsDao {

    @Query("SELECT * FROM lyrics WHERE song_id = :songId")
    abstract suspend fun forSong(songId: String): List<LyricsEntity>

    /** Saves one answer and keeps only the [keep] songs asked about last. */
    @Transaction
    open suspend fun save(lyrics: LyricsEntity, keep: Int) {
        upsert(lyrics)
        trim(keep)
    }

    @Upsert
    protected abstract suspend fun upsert(lyrics: LyricsEntity)

    @Query(
        "DELETE FROM lyrics WHERE song_id NOT IN " +
            "(SELECT song_id FROM lyrics GROUP BY song_id ORDER BY MAX(fetched_at) DESC, song_id LIMIT :keep)",
    )
    protected abstract suspend fun trim(keep: Int)

    @Query("SELECT COUNT(DISTINCT song_id) FROM lyrics WHERE outcome = 'WORDS'")
    abstract fun songsWithWords(): Flow<Int>

    @Query("SELECT offset_ms FROM lyrics_offset WHERE song_id = :songId AND provider_id = :providerId")
    abstract fun offset(songId: String, providerId: String): Flow<Long?>

    @Upsert
    abstract suspend fun saveOffset(offset: LyricsOffsetEntity)

    @Query("DELETE FROM lyrics_offset WHERE song_id = :songId AND provider_id = :providerId")
    abstract suspend fun deleteOffset(songId: String, providerId: String)

    @Transaction
    open suspend fun clear() {
        deleteLyrics()
        deleteOffsets()
    }

    @Query("DELETE FROM lyrics")
    protected abstract suspend fun deleteLyrics()

    @Query("DELETE FROM lyrics_offset")
    protected abstract suspend fun deleteOffsets()
}
