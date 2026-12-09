package com.opentune.app.playback.state

import android.util.Log
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Player
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.opentune.app.domain.repository.PlaybackQueueRepository
import com.opentune.app.playback.controller.await
import com.opentune.app.playback.session.SessionQueueGate
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The service's saved queue (3G, CLAUDE.md §3.4), on the player's thread ([main]):
 *
 * 1. [start] loads and checks the saved queue once and, if the player is still empty, loads it
 *    **paused and unprepared** (no stream is resolved, no provider is asked).
 * 2. Only then does saving start ([QueueSaveScheduler], fed by [QueuePersister]), and only a queue
 *    changed in this lifetime is ever written.
 * 3. [restored] completes when step 1 has finished (also after a load failure or cancellation);
 *    the session callback makes incoming songs wait for it.
 * 4. [release] captures the final snapshot before the player is released and writes it in
 *    [finalScope] (the application scope), never blocking the main thread.
 *
 * Playback resumption ([resumption]) reuses the same loading and checks.
 */
@OptIn(UnstableApi::class)
class QueuePersistence(
    private val player: Player,
    private val repository: PlaybackQueueRepository,
    private val restoreShuffleOrder: (List<String>) -> Unit,
    main: CoroutineDispatcher,
    io: CoroutineDispatcher,
    private val finalScope: CoroutineScope,
    private val clock: Clock,
) : SessionQueueGate {

    private val scope = CoroutineScope(SupervisorJob() + main)
    private val restorer = QueueRestorer(repository, io)
    private val scheduler = QueueSaveScheduler(
        scope = scope,
        io = io,
        repository = repository,
        capture = { QueueSnapshots.of(player.captureQueue(), clock.instant()) },
        onWriteFailed = { Log.w(TAG, "Saving the queue failed (${it::class.simpleName})") },
    )
    private val persister = QueuePersister(scheduler)
    private val restoredFuture = SettableFuture.create<Unit>()

    override val restored: ListenableFuture<*> = restoredFuture

    /** What the startup restore did, for tests and logs. */
    @VisibleForTesting
    var startupOutcome: QueueValidation? = null
        private set

    fun start() {
        scope.launch {
            try {
                val validation = restorer.load()
                startupOutcome = validation
                log(validation)
                if (validation is QueueValidation.Restorable && player.mediaItemCount == 0) {
                    restorer.apply(validation.plan, player, restoreShuffleOrder)
                }
                player.addListener(persister)
                scheduler.start()
            } finally {
                restoredFuture.set(Unit)
            }
        }
    }

    /**
     * Media3 asks for this when Play is pressed on an empty player. Nothing is resumed once the
     * queue was changed in this lifetime (an empty queue is then the user's, e.g. after clearing
     * it). With [isForPlayback] the saved shuffle order and modes are set up for the songs Media3
     * is about to set; otherwise the player is left alone and only the songs are returned.
     */
    override fun resumption(isForPlayback: Boolean): ListenableFuture<MediaItemsWithStartPosition> {
        val result = SettableFuture.create<MediaItemsWithStartPosition>()
        scope.launch {
            try {
                restoredFuture.await() // normally done already: Media3 asks only for an empty player
                val validation = if (scheduler.armed) null else restorer.load()
                if (validation !is QueueValidation.Restorable) {
                    result.setException(UnsupportedOperationException("Nothing to resume"))
                    return@launch
                }
                val plan = validation.plan
                if (isForPlayback) {
                    plan.shuffleOrder?.let { order -> restoreShuffleOrder(order.map { plan.entries[it].songId }) }
                    player.shuffleModeEnabled = plan.shuffleEnabled
                    player.repeatMode = plan.repeatMode.toMedia3()
                }
                result.set(MediaItemsWithStartPosition(plan.entries.map { it.toMediaItem() }, plan.startIndex, plan.startPositionMs))
            } catch (e: Throwable) {
                result.setException(e)
                if (e is CancellationException) throw e
            }
        }
        return result
    }

    /** Stops saving and writes the final snapshot (call before the player is released). */
    fun release(): Job? {
        val finalWrite = scheduler.finalSave(finalScope)
        player.removeListener(persister)
        scope.cancel()
        return finalWrite
    }

    private fun log(validation: QueueValidation) {
        val message = when (validation) {
            QueueValidation.NothingSaved -> return
            is QueueValidation.NewerFormat -> "Saved queue has a newer format (${validation.version}); left alone"
            is QueueValidation.Empty -> "Saved queue has no usable song (${validation.droppedRows} rows dropped)"
            is QueueValidation.LoadFailed -> "Loading the saved queue failed (${validation.error::class.simpleName})"
            is QueueValidation.Restorable -> {
                val plan = validation.plan
                if (plan.droppedRows == 0 && plan.currentKept) return
                "Restored ${plan.entries.size} songs, ${plan.droppedRows} rows dropped, current kept: ${plan.currentKept}"
            }
        }
        Log.w(TAG, message)
    }

    private companion object {
        const val TAG = "OpenTunePlayback"
    }
}
