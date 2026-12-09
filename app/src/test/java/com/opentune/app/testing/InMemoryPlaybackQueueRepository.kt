package com.opentune.app.testing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SavedPlaybackState
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.repository.PlaybackQueueRepository

/**
 * In-memory [PlaybackQueueRepository] with the Room rules: a queue save replaces songs and state
 * together; a state save changes only the state. Records every write; [failWith] makes writes fail.
 */
class InMemoryPlaybackQueueRepository(var saved: SavedQueue? = null) : PlaybackQueueRepository {
    val writes = mutableListOf<Write>()
    var failWith: AppError? = null

    sealed interface Write {
        data class Queue(val queue: SavedQueue) : Write
        data class State(val state: SavedPlaybackState) : Write
    }

    override suspend fun load(): AppResult<SavedQueue?> = AppResult.Success(saved)

    override suspend fun saveQueue(queue: SavedQueue): AppResult<Unit> {
        failWith?.let { return AppResult.Failure(it) }
        writes += Write.Queue(queue)
        saved = queue
        return AppResult.Success(Unit)
    }

    override suspend fun saveState(state: SavedPlaybackState): AppResult<Unit> {
        failWith?.let { return AppResult.Failure(it) }
        writes += Write.State(state)
        saved = SavedQueue(saved?.entries.orEmpty(), state)
        return AppResult.Success(Unit)
    }
}
