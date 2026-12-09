package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SavedPlaybackState
import com.opentune.app.domain.model.SavedQueue

/**
 * The saved playback queue (CLAUDE.md §3.4). One queue at most.
 *
 * - [saveQueue] replaces every saved song and the state in one transaction: a reader sees the old
 *   save or the new one, never a mix, also when the write is interrupted.
 * - [saveState] changes only the state (position, current song, modes), for when the songs and
 *   their order are unchanged.
 * - Nothing here validates songs; restoring does (`SavedQueueValidator`).
 */
interface PlaybackQueueRepository {
    /** The saved queue, or null when nothing was saved (no state row). */
    suspend fun load(): AppResult<SavedQueue?>

    suspend fun saveQueue(queue: SavedQueue): AppResult<Unit>

    suspend fun saveState(state: SavedPlaybackState): AppResult<Unit>
}
