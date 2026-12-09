package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * One accepted cross-provider match. The primary key (song_id, provider_id) allows one match per
 * song and provider, so a song can never hold two conflicting matches on one provider. Separate
 * from song_identity, whose meaning (which refs *are* the song) is never changed by matching.
 */
@Entity(
    tableName = "song_match",
    primaryKeys = ["song_id", "provider_id"],
    indices = [Index(value = ["provider_id", "external_id"])],
)
data class SongMatchEntity(
    @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "provider_id") val providerId: String,
    @ColumnInfo(name = "external_id") val externalId: String,
    @ColumnInfo(name = "confidence") val confidence: Double,
    @ColumnInfo(name = "matcher_version") val matcherVersion: Int,
    /** Epoch milliseconds (UTC), from the injected clock. */
    @ColumnInfo(name = "matched_at") val matchedAt: Long,
)
