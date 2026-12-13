package com.opentune.app.ui.feature.queue

import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueUiStateTest {

    private val songs = listOf("a", "b", "c", "d", "e").map { UiFixtures.entry(it, "Song $it", "Artist") }
    private fun ids(vararg id: String) = id.map(::SongId)
    private val QueueUiState.earlierIds get() = earlier.map { it.id }
    private val QueueUiState.upcomingIds get() = upcoming.map { it.id }

    @Test
    fun `the queue is split round the playing song, in queue order`() {
        val queue = queueOf(UiFixtures.playing(*songs.toTypedArray(), index = 2))
        assertEquals(SongId("c"), queue.current?.id)
        assertEquals(ids("a", "b"), queue.earlierIds)
        assertEquals(ids("d", "e"), queue.upcomingIds)
        assertEquals(5, queue.songs)
        assertTrue(queue.canRearrange)
    }

    @Test
    fun `while shuffled nothing is claimed about what comes next and moving is off`() {
        val state = UiFixtures.playing(*songs.toTypedArray(), index = 2).copy(shuffleEnabled = true)
        val queue = queueOf(state)
        assertEquals(emptyList<SongId>(), queue.earlierIds)
        assertEquals(ids("a", "b", "d", "e"), queue.upcomingIds)
        assertFalse(queue.canRearrange)
        assertFalse(queue.endsHere)
    }

    @Test
    fun `a song waiting for undo is left out`() {
        val queue = queueOf(UiFixtures.playing(*songs.toTypedArray(), index = 1), hidden = SongId("d"))
        assertEquals(ids("c", "e"), queue.upcomingIds)
        assertEquals(4, queue.songs)
    }

    @Test
    fun `a move playback hasn't confirmed is shown at once`() {
        val order = ids("a", "b", "d", "c", "e")
        val queue = queueOf(UiFixtures.playing(*songs.toTypedArray(), index = 1), order = order)
        assertEquals(ids("d", "c", "e"), queue.upcomingIds)
    }

    @Test
    fun `the last song ends the queue unless repeat starts it again`() {
        val last = UiFixtures.playing(*songs.toTypedArray(), index = 4)
        assertTrue(queueOf(last).endsHere)
        assertFalse(queueOf(last.copy(repeatMode = RepeatMode.ALL)).endsHere)
        assertTrue(queueOf(last.copy(repeatMode = RepeatMode.ONE)).endsHere)
    }

    @Test
    fun `while reconnecting the queue says so and moving waits`() {
        val state = UiFixtures.playing(*songs.toTypedArray()).copy(connection = ConnectionStatus.CONNECTING)
        val queue = queueOf(state)
        assertEquals(QueueStatus.CONNECTING, queue.status)
        assertFalse(queue.canRearrange)
        assertEquals(QueueStatus.UPDATING, queueOf(UiFixtures.playing(*songs.toTypedArray()), updating = true).status)
        assertTrue(queueOf(UiFixtures.playing(*songs.toTypedArray()), updating = true).canRearrange)
    }

    @Test
    fun `nothing queued is an empty queue`() {
        val queue = queueOf(UiFixtures.nothingQueued())
        assertNull(queue.current)
        assertEquals(0, queue.songs)
    }

    @Test
    fun `moving down within the songs to come names the song it follows`() {
        val move = moveWithin(ids("a", "b", "c", "d", "e"), ids("c", "d", "e"), SongId("b"), SongId("c"), 2)
        assertEquals(SongId("e"), move?.after)
        assertEquals(ids("a", "b", "d", "e", "c"), move?.order)
    }

    @Test
    fun `moving to the top of the songs to come puts it right after the playing song`() {
        val move = moveWithin(ids("a", "b", "c", "d", "e"), ids("c", "d", "e"), SongId("b"), SongId("e"), 0)
        assertEquals(SongId("b"), move?.after)
        assertEquals(ids("a", "b", "e", "c", "d"), move?.order)
    }

    @Test
    fun `moving to the top of the earlier songs puts it at the very front`() {
        val move = moveWithin(ids("a", "b", "c", "d", "e"), ids("a", "b"), null, SongId("b"), 0)
        assertNull(move?.after)
        assertEquals(SongId("b"), move?.song)
        assertEquals(ids("b", "a", "c", "d", "e"), move?.order)
    }

    @Test
    fun `a song that wouldn't move, or isn't in that part, sends nothing`() {
        val queue = ids("a", "b", "c")
        assertNull(moveWithin(queue, ids("b", "c"), SongId("a"), SongId("b"), 0))
        assertNull(moveWithin(queue, ids("b", "c"), SongId("a"), SongId("a"), 1))
    }

    @Test
    fun `a move past either end stops at the end`() {
        val move = moveWithin(ids("a", "b", "c", "d"), ids("b", "c", "d"), SongId("a"), SongId("b"), 9)
        assertEquals(SongId("d"), move?.after)
    }

    @Test
    fun `a swipe starting near either side of the screen is left to Android's Back gesture`() {
        assertFalse(swipeMayStart(x = 20f, windowWidth = 1080f, edge = 66f))
        assertFalse(swipeMayStart(x = 1050f, windowWidth = 1080f, edge = 66f))
        assertTrue(swipeMayStart(x = 66f, windowWidth = 1080f, edge = 66f))
        assertTrue(swipeMayStart(x = 540f, windowWidth = 1080f, edge = 66f))
    }
}
