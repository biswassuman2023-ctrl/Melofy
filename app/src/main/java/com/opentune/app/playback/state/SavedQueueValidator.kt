package com.opentune.app.playback.state

import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.SavedPlaybackState
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.model.SavedQueueEntry
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.playback.source.SongUri

/** What restoring should do with a saved queue. */
sealed interface QueueValidation {
    /** No state row (or one with an impossible format version): nothing to restore. */
    data object NothingSaved : QueueValidation

    /** Saved by a newer app version; left alone (never restored, never deleted here). */
    data class NewerFormat(val version: Int) : QueueValidation

    /** Saved, but no song is usable (an empty queue, or every row invalid). */
    data class Empty(val droppedRows: Int) : QueueValidation

    data class Restorable(val plan: RestorePlan) : QueueValidation

    /** The saved queue couldn't be read (a database error). Not produced by [SavedQueueValidator]. */
    data class LoadFailed(val error: AppError) : QueueValidation
}

/**
 * A checked queue, ready to load into the player: the valid songs in playlist order, where to
 * start, and the modes. [shuffleOrder] holds indices into [entries] in shuffled playing order;
 * null when shuffle is off or no shuffle rank survived (a fresh shuffle is made then).
 */
data class RestorePlan(
    val entries: List<SavedQueueEntry>,
    val startIndex: Int,
    val startPositionMs: Long,
    val shuffleEnabled: Boolean,
    val shuffleOrder: List<Int>?,
    val repeatMode: SavedRepeatMode,
    /** Rows left out as invalid or duplicate. */
    val droppedRows: Int,
    /** Whether the saved current song survived (otherwise the next valid one starts at 0). */
    val currentKept: Boolean,
)

/**
 * Checks a saved queue before it is restored (CLAUDE.md §3.4). Pure, deterministic and never
 * throws: invalid rows are dropped and the valid rest is restored.
 *
 * - A row is valid when its song id isn't blank and its song address parses ([SongUri.parse],
 *   which also reads older address formats) to the same song id. The first copy of a song id wins.
 * - Gaps in the saved positions and a queue length that doesn't match are tolerated.
 * - The current song is found by its saved song id, else by the saved index. If it was dropped,
 *   the next valid song (or the first) becomes current at position 0.
 * - A negative position, or one beyond a known duration, becomes 0. Negative durations are dropped.
 * - Shuffle ranks keep their relative order; songs without a rank follow in playlist order.
 */
object SavedQueueValidator {

    fun validate(saved: SavedQueue?): QueueValidation {
        if (saved == null || saved.state.formatVersion < 1) return QueueValidation.NothingSaved
        val state = saved.state
        if (state.formatVersion > SavedPlaybackState.FORMAT_VERSION) return QueueValidation.NewerFormat(state.formatVersion)
        val rows = saved.entries.sortedBy { it.position }
        val seen = HashSet<String>()
        val valid = rows.filter { it.isValid() && seen.add(it.songId) }
            .map { it.copy(durationMs = it.durationMs?.takeIf { duration -> duration >= 0 }) }
        val dropped = rows.size - valid.size
        if (valid.isEmpty()) return QueueValidation.Empty(rows.size)

        val savedCurrent = state.currentSongId?.let { id -> rows.firstOrNull { it.songId == id } }
            ?: rows.firstOrNull { it.position == state.currentIndex }
        val keptIndex = savedCurrent?.let { current -> valid.indexOfFirst { it.position == current.position && it.songId == current.songId } }
            ?.takeIf { it >= 0 }
        val startIndex = keptIndex ?: nextValid(valid, savedCurrent?.position ?: state.currentIndex)
        val duration = valid[startIndex].durationMs
        val position = state.positionMs.takeIf { keptIndex != null && it >= 0 && (duration == null || it <= duration) } ?: 0L

        return QueueValidation.Restorable(
            RestorePlan(
                entries = valid,
                startIndex = startIndex,
                startPositionMs = position,
                shuffleEnabled = state.shuffleEnabled,
                shuffleOrder = if (state.shuffleEnabled) shuffleOrder(valid) else null,
                repeatMode = state.repeatMode,
                droppedRows = dropped,
                currentKept = keptIndex != null,
            ),
        )
    }

    private fun SavedQueueEntry.isValid(): Boolean =
        songId.isNotBlank() && SongUri.parse(songUri)?.songId?.value == songId

    /** The first valid song saved after [position], else the first valid song. */
    private fun nextValid(valid: List<SavedQueueEntry>, position: Int): Int =
        valid.indexOfFirst { it.position > position }.takeIf { it >= 0 } ?: 0

    private fun shuffleOrder(valid: List<SavedQueueEntry>): List<Int>? {
        val ranked = valid.indices.filter { valid[it].shufflePosition != null }
        if (ranked.isEmpty()) return null
        val ordered = ranked.sortedWith(compareBy<Int>({ valid[it].shufflePosition }, { it }))
        return ordered + valid.indices.filter { valid[it].shufflePosition == null }
    }
}
