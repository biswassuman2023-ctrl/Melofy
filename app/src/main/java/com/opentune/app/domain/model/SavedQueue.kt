package com.opentune.app.domain.model

import java.time.Instant

/**
 * The playback queue as saved for restoring after the service or process is gone (CLAUDE.md §3.4).
 * Values are kept as stored: rows may be invalid (edited or half-written) and are checked when
 * restoring, never here. Never holds a stream URL.
 */
data class SavedQueue(
    /** Rows in ascending [SavedQueueEntry.position]. */
    val entries: List<SavedQueueEntry>,
    val state: SavedPlaybackState,
)

/** One saved song in the queue. [songUri] is the item's complete song address, exactly as played. */
data class SavedQueueEntry(
    /** The playlist index the song was saved at (0-based). */
    val position: Int,
    val songId: String,
    val songUri: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val artworkUrl: String?,
    val durationMs: Long?,
    /** Rank in the shuffled playing order; null when shuffle was off. */
    val shufflePosition: Int?,
)

/** Everything about the queue that is not a song. */
data class SavedPlaybackState(
    val formatVersion: Int,
    val queueLength: Int,
    val currentIndex: Int,
    val currentSongId: String?,
    val positionMs: Long,
    val shuffleEnabled: Boolean,
    val repeatMode: SavedRepeatMode,
    val savedAt: Instant,
) {
    companion object {
        /** The format this app writes and can read. A newer saved format is left alone. */
        const val FORMAT_VERSION = 1
    }
}

/** Repeat mode, stored by its stable name (never a Media3 number). */
enum class SavedRepeatMode {
    OFF,
    ONE,
    ALL,
    ;

    companion object {
        /** The mode called [name]; an unknown or missing name is [OFF]. */
        fun fromName(name: String?): SavedRepeatMode = entries.firstOrNull { it.name == name } ?: OFF
    }
}
