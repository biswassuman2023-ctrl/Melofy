package com.opentune.app.playback.state

import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.playback.state.SavedQueueFixtures.SAVED_AT
import com.opentune.app.playback.state.SavedQueueFixtures.uri
import com.opentune.app.testing.InMemoryPlaybackQueueRepository
import com.opentune.app.testing.InMemoryPlaybackQueueRepository.Write
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The save timing and write rules of [QueueSaveScheduler], which [QueuePersister] drives. */
@OptIn(ExperimentalCoroutinesApi::class)
class QueuePersisterTest {

    private val repository = InMemoryPlaybackQueueRepository()
    private var player = capture(listOf("a", "b"), position = 0)
    private var captures = 0
    private val failures = mutableListOf<AppError>()

    private fun capture(ids: List<String>, position: Long, current: Int = 0) = PlayerCapture(
        items = ids.map { CapturedItem(it, uri(it), "Song $it", "Artist", null, null, 200_000) },
        currentIndex = current,
        positionMs = position,
        shuffleEnabled = false,
        shuffledOrder = ids.indices.toList(),
        repeatMode = SavedRepeatMode.OFF,
    )

    private fun TestScope.scheduler(scope: CoroutineScope = this.backgroundScope): QueueSaveScheduler {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return QueueSaveScheduler(
            scope = scope,
            io = dispatcher,
            repository = repository,
            capture = {
                captures++
                QueueSnapshots.of(player, SAVED_AT)
            },
            onWriteFailed = { failures += it },
        )
    }

    @Test
    fun `nothing is saved before start or before the first change`() = runTest {
        val saver = scheduler()
        saver.changed()
        saver.playingChanged(true)
        advanceTimeBy(60_000)
        assertTrue(repository.writes.isEmpty())

        saver.start()
        advanceTimeBy(60_000)
        assertTrue("an untouched startup queue must not be written", repository.writes.isEmpty())
        assertNull(saver.finalSave(backgroundScope))
        advanceUntilIdle()
        assertTrue(repository.writes.isEmpty())
    }

    @Test
    fun `changes are debounced by 500 ms and only the newest snapshot is written`() = runTest {
        val saver = scheduler().also { it.start() }

        saver.changed()
        player = capture(listOf("a", "b", "c"), position = 0)
        advanceTimeBy(300)
        saver.changed()
        player = capture(listOf("a", "b", "c", "d"), position = 0)
        advanceTimeBy(199)
        runCurrent()
        assertTrue("written before 500 ms", repository.writes.isEmpty())

        advanceTimeBy(2)
        runCurrent()
        assertEquals(1, repository.writes.size)
        val written = (repository.writes.single() as Write.Queue).queue
        assertEquals(listOf("a", "b", "c", "d"), written.entries.map { it.songId })

        advanceTimeBy(600) // the change during the wait was folded into that write
        assertEquals(1, repository.writes.size)
    }

    @Test
    fun `unchanged songs update only the state row and changed songs replace everything`() = runTest {
        val saver = scheduler().also { it.start() }

        saver.changed()
        advanceTimeBy(501)
        player = capture(listOf("a", "b"), position = 7_000, current = 1)
        saver.changed()
        advanceTimeBy(501)
        player = capture(listOf("b", "a"), position = 7_000, current = 0)
        saver.changed()
        advanceTimeBy(501)

        assertEquals(listOf(Write.Queue::class, Write.State::class, Write.Queue::class), repository.writes.map { it::class })
        val state = (repository.writes[1] as Write.State).state
        assertEquals(7_000, state.positionMs)
        assertEquals("b", state.currentSongId)
    }

    @Test
    fun `a failed write is reported and the next write replaces everything`() = runTest {
        val saver = scheduler().also { it.start() }
        saver.changed()
        advanceTimeBy(501)
        repository.failWith = AppError.Unexpected("disk full")
        player = capture(listOf("a", "b"), position = 1_000)
        saver.changed()
        advanceTimeBy(501)
        repository.failWith = null
        player = capture(listOf("a", "b"), position = 2_000)
        saver.changed()
        advanceTimeBy(501)

        assertEquals(listOf(AppError.Unexpected("disk full")), failures)
        assertEquals(listOf(Write.Queue::class, Write.Queue::class), repository.writes.map { it::class })
    }

    @Test
    fun `the position is saved every 10 seconds only while playing`() = runTest {
        val saver = scheduler().also { it.start() }
        saver.changed()
        advanceTimeBy(501)
        val afterStart = repository.writes.size

        saver.playingChanged(true)
        player = capture(listOf("a", "b"), position = 10_000)
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals("no save before 10 s + debounce", afterStart, repository.writes.size)
        advanceTimeBy(501)
        assertEquals(afterStart + 1, repository.writes.size)
        player = capture(listOf("a", "b"), position = 20_000)
        advanceTimeBy(10_000)
        assertEquals(afterStart + 2, repository.writes.size)
        assertEquals(20_000L, repository.saved?.state?.positionMs)

        saver.playingChanged(false)
        advanceTimeBy(60_000)
        assertEquals("the timer stops when playback stops", afterStart + 2, repository.writes.size)
    }

    @Test
    fun `the final save captures now and is written in the longer-lived scope`() = runTest {
        val serviceScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val saver = scheduler(serviceScope).also { it.start() }
        saver.changed() // pending, not yet written
        player = capture(listOf("x"), position = 4_000)

        val applicationScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val finalWrite = saver.finalSave(applicationScope)
        serviceScope.cancel() // the service is gone; the final write must still land
        player = capture(listOf("too", "late"), position = 0)
        advanceUntilIdle()

        assertTrue(finalWrite != null && finalWrite.isCompleted)
        assertEquals(listOf("x"), repository.saved?.entries?.map { it.songId })
        assertEquals(4_000L, repository.saved?.state?.positionMs)
        assertEquals(1, repository.writes.size)

        saver.changed() // stopped: ignored
        advanceUntilIdle()
        assertEquals(1, repository.writes.size)
        assertNull("only one final save", saver.finalSave(applicationScope))
        applicationScope.cancel()
    }

    @Test
    fun `an empty queue is saved only when it comes from a change`() = runTest {
        val saver = scheduler().also { it.start() }
        player = capture(emptyList(), position = 0)
        advanceTimeBy(5_000)
        assertTrue(repository.writes.isEmpty())

        saver.changed() // e.g. the user cleared the queue
        advanceTimeBy(501)
        assertEquals(0, repository.saved?.state?.queueLength)
        assertTrue(repository.saved?.entries.orEmpty().isEmpty())
        assertTrue(captures >= 1)
    }
}
