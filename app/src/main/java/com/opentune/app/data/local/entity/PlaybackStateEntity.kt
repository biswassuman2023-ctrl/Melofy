package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The saved queue's state (CLAUDE.md §3.4): a single row whose [id] is always [ROW_ID]
 * (enforced by `PlaybackQueueDao`, as Room can't declare a CHECK constraint).
 */
@Entity(tableName = "playback_state")
data class PlaybackStateEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: Int = ROW_ID,
    @ColumnInfo(name = "format_version") val formatVersion: Int,
    @ColumnInfo(name = "queue_length") val queueLength: Int,
    @ColumnInfo(name = "current_index") val currentIndex: Int,
    @ColumnInfo(name = "current_song_id") val currentSongId: String?,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    @ColumnInfo(name = "shuffle_enabled") val shuffleEnabled: Boolean,
    /** `OFF`, `ONE` or `ALL`; never a Media3 number. */
    @ColumnInfo(name = "repeat_mode") val repeatMode: String,
    /** Epoch milliseconds (UTC), from the injected clock. */
    @ColumnInfo(name = "saved_at") val savedAt: Long,
) {
    companion object {
        const val ROW_ID = 0
    }
}
