package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * A playlist brought from elsewhere, until the user is done with it: from another service's file, while
 * its songs are looked for, or from a link (Room 7), while its pages are read. Only one from a link has
 * a [source]; one from a file has a fingerprint of its name and songs as its [sourceId].
 */
@Entity(tableName = "playlist_import")
data class PlaylistImportEntity(
    @PrimaryKey @ColumnInfo(name = "import_id") val importId: String,
    @ColumnInfo(name = "name") val name: String,
    /** The playlist its songs go into, made with the first one found. */
    @ColumnInfo(name = "playlist_id") val playlistId: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    /** The provider the link leads to, and its own id for the playlist. */
    @ColumnInfo(name = "source") val source: String? = null,
    @ColumnInfo(name = "source_id") val sourceId: String? = null,
    @ColumnInfo(name = "owner") val owner: String? = null,
    @ColumnInfo(name = "artwork_url") val artworkUrl: String? = null,
    /** How many songs the source says there are. */
    @ColumnInfo(name = "total") val total: Int? = null,
    /** Where the next page is; null once every page was read. */
    @ColumnInfo(name = "next_page") val nextPage: String? = null,
    /** A `LinkStage`'s name, or for one from a file a `FileStage`'s. */
    @ColumnInfo(name = "stage") val stage: String? = null,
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
    /** From a file: a `FileSongState`'s name. From a link: `WAITING` or `UNAVAILABLE`. */
    @ColumnInfo(name = "state") val state: String,
    /**
     * From a link: the source's id for the song; null when it can't be played. From a file: the
     * recording it stands for, as `provider/id`, so the same one is counted once.
     */
    @ColumnInfo(name = "external_id") val externalId: String? = null,
    @ColumnInfo(name = "artwork_url") val artworkUrl: String? = null,
    @ColumnInfo(name = "duration_ms") val durationMs: Long? = null,
    // From a file only (Room 8).
    /** Whether the user wants it. */
    @ColumnInfo(name = "picked", defaultValue = "1") val picked: Boolean = true,
    /** The recording it stands for, and the others that came up, as `FoundSongs` writes them. */
    @ColumnInfo(name = "found") val found: String? = null,
    @ColumnInfo(name = "choices") val choices: String? = null,
) {
    companion object {
        const val WAITING = "WAITING"
        const val UNAVAILABLE = "UNAVAILABLE"
    }
}
