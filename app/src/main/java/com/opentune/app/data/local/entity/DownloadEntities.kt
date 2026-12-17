package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A song to keep on the phone, or kept. There is a row only while something wants it
 * ([DownloadOwnerEntity]). The address it comes from is never stored: it is asked for each time.
 */
@Entity(
    tableName = "download",
    foreignKeys = [ForeignKey(entity = SongEntity::class, parentColumns = ["song_id"], childColumns = ["song_id"])],
)
data class DownloadEntity(
    @PrimaryKey @ColumnInfo(name = "song_id") val songId: String,
    /** The source it comes from. */
    @ColumnInfo(name = "provider_id") val providerId: String,
    @ColumnInfo(name = "external_id") val externalId: String,
    /** `WAITING`, `DONE`, `FAILED`, or `LEFT_OUT` (a kept list's song the user took off the phone). What is being fetched right now is known only in memory. */
    @ColumnInfo(name = "state") val state: String,
    /** Why it failed, a `DownloadProblem`. */
    @ColumnInfo(name = "problem") val problem: String?,
    /** In Melofy's own downloads folder; null until it is all there. */
    @ColumnInfo(name = "file_name") val fileName: String?,
    @ColumnInfo(name = "bytes") val bytes: Long?,
    @ColumnInfo(name = "requested_at") val requestedAt: Long,
)

/** Why a song is kept: for itself, with the favourites, or with a playlist. A song stays while one of these wants it. */
@Entity(
    tableName = "download_owner",
    primaryKeys = ["owner", "song_id"],
    foreignKeys = [
        ForeignKey(
            entity = DownloadEntity::class,
            parentColumns = ["song_id"],
            childColumns = ["song_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("song_id")],
)
data class DownloadOwnerEntity(
    @ColumnInfo(name = "owner") val owner: String,
    @ColumnInfo(name = "song_id") val songId: String,
)
