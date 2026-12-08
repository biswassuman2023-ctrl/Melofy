package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * Maps one provider-specific song identifier to Melofy's song id.
 *
 * The primary key (provider_id, external_id) makes each provider identifier unique, while
 * several rows may share one song_id: that is how one Melofy song will later be linked to
 * identifiers from several providers.
 */
@Entity(
    tableName = "song_identity",
    primaryKeys = ["provider_id", "external_id"],
    indices = [Index("song_id")],
)
data class SongIdentityEntity(
    @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "provider_id") val providerId: String,
    @ColumnInfo(name = "external_id") val externalId: String,
)
