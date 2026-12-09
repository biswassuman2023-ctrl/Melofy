package com.opentune.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.opentune.app.data.local.entity.SongMatchEntity

@Dao
abstract class SongMatchDao {

    @Query(
        "SELECT * FROM song_match WHERE song_id = :songId AND matcher_version = :matcherVersion " +
            "ORDER BY confidence DESC, provider_id ASC",
    )
    abstract suspend fun matchesFor(songId: String, matcherVersion: Int): List<SongMatchEntity>

    @Upsert
    abstract suspend fun upsert(entity: SongMatchEntity)

    @Query("DELETE FROM song_match WHERE song_id = :songId AND provider_id = :providerId AND external_id = :externalId")
    abstract suspend fun delete(songId: String, providerId: String, externalId: String)

    @Query("SELECT COUNT(*) FROM song_identity WHERE song_id = :songId")
    abstract suspend fun identityRows(songId: String): Int

    @Query("SELECT COUNT(*) FROM song_identity WHERE song_id = :songId AND provider_id = :providerId AND external_id = :externalId")
    abstract suspend fun ownsRef(songId: String, providerId: String, externalId: String): Int

    /**
     * Saves [entity] if its song exists in song_identity and the ref is not already one of the
     * song's own refs. Returns whether it was saved. Runs in one transaction.
     */
    @Transaction
    open suspend fun saveIfValid(entity: SongMatchEntity): Boolean {
        if (identityRows(entity.songId) == 0) return false
        if (ownsRef(entity.songId, entity.providerId, entity.externalId) > 0) return false
        upsert(entity)
        return true
    }
}
