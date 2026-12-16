package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * What the library shows of a song it holds. There is a row only while a favourite, a playlist or
 * the play history uses it. Its provider refs are in `song_identity`; a stream URL is never stored.
 */
@Entity(tableName = "song")
data class SongEntity(
    @PrimaryKey @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "title") val title: String,
    /** The artists as one display line. */
    @ColumnInfo(name = "artist") val artist: String?,
    @ColumnInfo(name = "album") val album: String?,
    @ColumnInfo(name = "artwork_url") val artworkUrl: String?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    @ColumnInfo(name = "isrc") val isrc: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "favourite",
    foreignKeys = [ForeignKey(entity = SongEntity::class, parentColumns = ["song_id"], childColumns = ["song_id"])],
)
data class FavouriteEntity(
    @PrimaryKey @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

/** One row per song, however often it was played. */
@Entity(
    tableName = "play_history",
    foreignKeys = [ForeignKey(entity = SongEntity::class, parentColumns = ["song_id"], childColumns = ["song_id"])],
    indices = [Index("last_played_at")],
)
data class PlayHistoryEntity(
    @PrimaryKey @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "last_played_at") val lastPlayedAt: Long,
    @ColumnInfo(name = "play_count") val playCount: Int,
)

@Entity(tableName = "playlist")
data class PlaylistEntity(
    @PrimaryKey @ColumnInfo(name = "playlist_id") val playlistId: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** A song's place in a playlist. Positions run from 0 without gaps. */
@Entity(
    tableName = "playlist_song",
    primaryKeys = ["playlist_id", "song_id"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["playlist_id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(entity = SongEntity::class, parentColumns = ["song_id"], childColumns = ["song_id"]),
    ],
    indices = [Index("song_id"), Index("playlist_id", "position")],
)
data class PlaylistSongEntity(
    @ColumnInfo(name = "playlist_id") val playlistId: String,
    @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "position") val position: Int,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)
