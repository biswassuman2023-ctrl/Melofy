package com.opentune.app.playback.state

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SavedQueueEntry
import com.opentune.app.domain.repository.PlaybackQueueRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * When and how the queue is written (CLAUDE.md §3.4). Pure coroutine logic, unit-tested;
 * [QueuePersister] feeds it player events.
 *
 * - Nothing is saved before [start] (called once restoring has finished), and nothing until the
 *   first [changed] after it ("armed"), so an empty or untouched startup queue never overwrites a
 *   save, and a save left alone (load failure, newer format) stays until the user changes the queue.
 * - [changed] asks for a save. One writer waits [debounce], then takes the newest snapshot
 *   ([capture], on [scope]: the player thread) and writes it on [io]. Requests during the wait or
 *   the write fold into the next one, so at most one write runs and older writes never land after
 *   newer ones.
 * - If the songs (with their shuffle ranks) are unchanged since the last successful write, only the
 *   state row is written; otherwise songs and state are replaced in one transaction.
 * - While playing, a save is asked for every [positionInterval]; [playingChanged] starts and stops it.
 * - [finalSave] captures the last snapshot now and writes it in the given longer-lived scope.
 */
class QueueSaveScheduler(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val repository: PlaybackQueueRepository,
    private val capture: () -> QueueSnapshot,
    private val onWriteFailed: (AppError) -> Unit = {},
    private val debounce: Duration = DEBOUNCE,
    private val positionInterval: Duration = POSITION_INTERVAL,
) {
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val writeLock = Mutex()
    private var lastWrittenEntries: List<SavedQueueEntry>? = null
    private var writer: Job? = null
    private var ticker: Job? = null
    private var stopped = false

    /** Whether saving has started (restoring finished). */
    var started = false
        private set

    /** Whether the queue changed since [start], so it is this lifetime's queue that gets saved. */
    var armed = false
        private set

    fun start() {
        if (started || stopped) return
        started = true
        writer = scope.launch {
            for (request in requests) {
                delay(debounce)
                requests.tryReceive() // folded into this write
                write(capture())
            }
        }
    }

    fun changed() {
        if (!started || stopped) return
        armed = true
        requests.trySend(Unit)
    }

    fun playingChanged(playing: Boolean) {
        ticker?.cancel()
        ticker = null
        if (!playing || !started || stopped) return
        ticker = scope.launch {
            while (isActive) {
                delay(positionInterval)
                changed()
            }
        }
    }

    /**
     * Stops saving and, if the queue changed in this lifetime, captures it now and writes it in
     * [finalScope] (which must outlive [scope]). Returns that write, or null if there is none.
     */
    fun finalSave(finalScope: CoroutineScope): Job? {
        if (stopped) return null
        stopped = true
        ticker?.cancel()
        writer?.cancel()
        requests.close()
        if (!started || !armed) return null
        val snapshot = capture()
        return finalScope.launch { write(snapshot) }
    }

    private suspend fun write(snapshot: QueueSnapshot) = withContext(NonCancellable + io) {
        writeLock.withLock {
            val stateOnly = snapshot.entries == lastWrittenEntries
            val result = if (stateOnly) repository.saveState(snapshot.state) else repository.saveQueue(snapshot.toSavedQueue())
            when (result) {
                is AppResult.Success -> lastWrittenEntries = snapshot.entries
                is AppResult.Failure -> {
                    lastWrittenEntries = null // the next write replaces everything
                    onWriteFailed(result.error)
                }
            }
        }
    }

    companion object {
        val DEBOUNCE = 500.milliseconds
        val POSITION_INTERVAL = 10.seconds
    }
}
