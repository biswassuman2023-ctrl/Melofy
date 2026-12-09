package com.opentune.app.playback.state

import com.opentune.app.domain.model.SavedPlaybackState
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.model.SavedQueueEntry
import com.opentune.app.domain.model.SavedRepeatMode
import java.time.Instant

/** One playlist item as read from the player: only what is saved (CLAUDE.md §3.4). */
data class CapturedItem(
    val mediaId: String,
    /** The item's song address exactly as the player holds it; null for an item without one. */
    val uri: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val artworkUrl: String?,
    val durationMs: Long?,
)

/**
 * The player's queue at one moment, read on the player thread. Deliberately holds nothing
 * transient (buffered position, playing or loading status, errors, connection, stream URLs).
 */
data class PlayerCapture(
    val items: List<CapturedItem>,
    val currentIndex: Int,
    val positionMs: Long,
    val shuffleEnabled: Boolean,
    /** Playlist indices in shuffled playing order, as the player will play them. */
    val shuffledOrder: List<Int>,
    val repeatMode: SavedRepeatMode,
)

/** What one save writes: the songs (with shuffle ranks) and the state. */
data class QueueSnapshot(
    val entries: List<SavedQueueEntry>,
    val state: SavedPlaybackState,
) {
    fun toSavedQueue() = SavedQueue(entries, state)
}

/** Turns a [PlayerCapture] into a [QueueSnapshot]. Pure; unit-tested. */
object QueueSnapshots {

    fun of(capture: PlayerCapture, savedAt: Instant): QueueSnapshot {
        val items = capture.items
        val ranks = if (capture.shuffleEnabled) shuffleRanks(capture.shuffledOrder, items.size) else null
        val entries = items.mapIndexed { index, item ->
            SavedQueueEntry(
                position = index,
                songId = item.mediaId,
                songUri = item.uri.orEmpty(),
                title = item.title,
                artist = item.artist,
                album = item.album,
                artworkUrl = item.artworkUrl,
                durationMs = item.durationMs?.takeIf { it >= 0 },
                shufflePosition = ranks?.get(index),
            )
        }
        val current = capture.currentIndex.takeIf { it in items.indices }
        val state = SavedPlaybackState(
            formatVersion = SavedPlaybackState.FORMAT_VERSION,
            queueLength = items.size,
            currentIndex = current ?: 0,
            currentSongId = current?.let { items[it].mediaId },
            positionMs = if (current == null) 0 else capture.positionMs.coerceAtLeast(0),
            shuffleEnabled = capture.shuffleEnabled,
            repeatMode = capture.repeatMode,
            savedAt = savedAt,
        )
        return QueueSnapshot(entries, state)
    }

    /** Each playlist index's rank in [order], or null when [order] isn't a permutation of 0 until [size]. */
    private fun shuffleRanks(order: List<Int>, size: Int): List<Int>? {
        if (order.size != size || order.toSet() != (0 until size).toSet()) return null
        val ranks = IntArray(size)
        order.forEachIndexed { rank, index -> ranks[index] = rank }
        return ranks.toList()
    }
}
