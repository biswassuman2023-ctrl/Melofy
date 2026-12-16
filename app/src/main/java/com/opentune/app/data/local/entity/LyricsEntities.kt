package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * One source's last answer about one song: its words as it sent them, or that it has none. The
 * words are read again each time, so a better reader needs no new request.
 */
@Entity(tableName = "lyrics", primaryKeys = ["song_id", "provider_id"])
data class LyricsEntity(
    @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "provider_id") val providerId: String,
    /** `WORDS`, `INSTRUMENTAL` or `NONE`. */
    @ColumnInfo(name = "outcome") val outcome: String,
    /** A `LyricsFormat` name; null without words. */
    @ColumnInfo(name = "format") val format: String? = null,
    @ColumnInfo(name = "text") val text: String? = null,
    @ColumnInfo(name = "source_url") val sourceUrl: String? = null,
    @ColumnInfo(name = "contributor") val contributor: String? = null,
    @ColumnInfo(name = "contributor_url") val contributorUrl: String? = null,
    /** Epoch milliseconds (UTC), from the injected clock. */
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long,
)

/** How much later (negative: sooner) the user wants one source's words of one song. */
@Entity(tableName = "lyrics_offset", primaryKeys = ["song_id", "provider_id"])
data class LyricsOffsetEntity(
    @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "provider_id") val providerId: String,
    @ColumnInfo(name = "offset_ms") val offsetMs: Long,
)
