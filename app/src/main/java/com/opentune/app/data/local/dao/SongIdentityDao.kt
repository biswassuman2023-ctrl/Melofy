package com.opentune.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.opentune.app.data.local.entity.SongIdentityEntity

@Dao
abstract class SongIdentityDao {

    @Query("SELECT song_id FROM song_identity WHERE provider_id = :providerId AND external_id = :externalId")
    abstract suspend fun findSongId(providerId: String, externalId: String): String?

    @Query("SELECT * FROM song_identity WHERE song_id = :songId")
    abstract suspend fun findBySongId(songId: String): List<SongIdentityEntity>

    /** Returns the new row id, or -1 if this provider identifier is already mapped. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(entity: SongIdentityEntity): Long

    /**
     * Returns the song id for each (providerId, externalId) pair, inserting a mapping with an
     * id from [newSongId] for pairs seen for the first time. Runs in one transaction.
     */
    @Transaction
    open suspend fun getOrCreate(
        pairs: List<Pair<String, String>>,
        newSongId: () -> String,
    ): Map<Pair<String, String>, String> = pairs.distinct().associateWith { (providerId, externalId) ->
        findSongId(providerId, externalId) ?: run {
            val created = SongIdentityEntity(newSongId(), providerId, externalId)
            insert(created)
            created.songId
        }
    }
}
