package com.opentune.app.playback.state

import androidx.media3.common.Player
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.repository.PlaybackQueueRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Loads and checks the saved queue, and loads a checked one into the player (CLAUDE.md §3.4).
 * Loading the player never prepares or plays it and so asks no provider for a stream: the player
 * stays stopped with the queue loaded, and the user's Play prepares the current song.
 */
class QueueRestorer(
    private val repository: PlaybackQueueRepository,
    private val io: CoroutineDispatcher,
) {
    /** The saved queue, checked; [QueueValidation.LoadFailed] if it couldn't be read. */
    suspend fun load(): QueueValidation = when (val result = withContext(io) { repository.load() }) {
        is AppResult.Success -> SavedQueueValidator.validate(result.value)
        is AppResult.Failure -> QueueValidation.LoadFailed(result.error)
    }

    /**
     * Loads [plan] into [player] (on its thread), in this order: songs with start index and position,
     * the exact shuffle order (through [restoreShuffleOrder], the shuffle keeper), shuffle, repeat.
     * Without a saved order, switching shuffle on makes a fresh one with the current song first.
     */
    fun apply(plan: RestorePlan, player: Player, restoreShuffleOrder: (List<String>) -> Unit) {
        player.setMediaItems(plan.entries.map { it.toMediaItem() }, plan.startIndex, plan.startPositionMs)
        plan.shuffleOrder?.let { order -> restoreShuffleOrder(order.map { plan.entries[it].songId }) }
        if (plan.shuffleEnabled) player.shuffleModeEnabled = true
        player.repeatMode = plan.repeatMode.toMedia3()
    }
}
