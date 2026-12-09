package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One song of the saved playback queue (CLAUDE.md §3.4), at its playlist [position]. Holds the
 * song's complete song address and display metadata, never a stream URL. No unique index on
 * song_id: an invalid duplicate is dropped when restoring instead of failing a save.
 */
@Entity(tableName = "queue_item")
data class QueueItemEntity(
    @PrimaryKey @ColumnInfo(name = "position") val position: Int,
    @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "song_uri") val songUri: String,
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "artist") val artist: String?,
    @ColumnInfo(name = "album") val album: String?,
    @ColumnInfo(name = "artwork_url") val artworkUrl: String?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    /** Rank in the shuffled playing order; null when shuffle was off. */
    @ColumnInfo(name = "shuffle_position") val shufflePosition: Int?,
)
