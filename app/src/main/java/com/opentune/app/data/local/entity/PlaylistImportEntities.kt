package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/** A playlist brought from another service's file, while its songs are looked for and until the user is done with it. */
@Entity(tableName = "playlist_import")
data class PlaylistImportEntity(
    @PrimaryKey @ColumnInfo(name = "import_id") val importId: String,
    @ColumnInfo(name = "name") val name: String,
    /** The playlist its songs go into, made with the first one found. */
    @ColumnInfo(name = "playlist_id") val playlistId: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "playlist_import_song",
    primaryKeys = ["import_id", "position"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistImportEntity::class,
            parentColumns = ["import_id"],
            childColumns = ["import_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PlaylistImportSongEntity(
    @ColumnInfo(name = "import_id") val importId: String,
    @ColumnInfo(name = "position") val position: Int,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "album") val album: String?,
    /** `WAITING`, `ADDED` or `NOT_FOUND`. */
    @ColumnInfo(name = "state") val state: String,
)
