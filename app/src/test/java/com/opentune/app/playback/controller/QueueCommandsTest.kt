package com.opentune.app.playback.controller

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.testing.ref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueCommandsTest {

    private fun song(id: String) = Song(SongId(id), "Title $id", listOf(ArtistCredit("A")), null, null, null, setOf(ref("p", id)))
    private fun ids(vararg ids: String) = ids.map { SongId(it) }
    private fun <T> AppResult<T>.value(): T = (this as AppResult.Success).value

    /** Applies [plan] the way Media3 would, so expectations read as the resulting queue. */
    private fun apply(queue: List<String>, plan: QueuePlan): Pair<List<String>, Int?> {
        val list = queue.toMutableList()
        var seek: Int? = null
        plan.ops.forEach { op ->
            when (op) {
                is QueueOp.Replace -> { list.clear(); list += op.songs.map { it.id.value }; seek = op.startIndex }
                is QueueOp.Insert -> list.addAll(op.index, op.songs.map { it.id.value })
                is QueueOp.Move -> list.add(op.to, list.removeAt(op.from))
                is QueueOp.SeekTo -> seek = op.index
            }
        }
        return list to seek
    }

    @Test
    fun `play keeps the first copy of each song and moves the start index with it`() {
        val plan = QueueCommands.play(listOf(song("a"), song("b"), song("a"), song("c")), startIndex = 3).value()

        assertEquals(listOf("a", "b", "c") to 2, apply(emptyList(), plan))
        assertTrue(plan.startPlayback)
        val dupStart = QueueCommands.play(listOf(song("a"), song("b"), song("a")), startIndex = 2).value()
        assertEquals(listOf("a", "b") to 0, apply(emptyList(), dupStart))
    }

    @Test
    fun `play refuses an empty list and an index outside it`() {
        assertTrue(QueueCommands.play(emptyList(), 0) is AppResult.Failure)
        assertTrue(QueueCommands.play(listOf(song("a")), 1) is AppResult.Failure)
        assertTrue(QueueCommands.play(listOf(song("a")), -1) is AppResult.Failure)
    }

    @Test
    fun `play now inserts after the current song and jumps to it`() {
        val plan = QueueCommands.playNow(ids("a", "b", "c"), current = 1, song("x")).value()

        assertEquals(listOf("a", "b", "x", "c") to 2, apply(listOf("a", "b", "c"), plan))
        assertTrue(plan.startPlayback)
    }

    @Test
    fun `play now selects a song that is already queued instead of copying it`() {
        val plan = QueueCommands.playNow(ids("a", "b", "c"), current = 0, song("c")).value()

        assertEquals(listOf(QueueOp.SeekTo(2)), plan.ops)
        assertTrue(plan.startPlayback)
    }

    @Test
    fun `play now on an empty queue starts that song`() {
        val plan = QueueCommands.playNow(emptyList(), current = null, song("x")).value()

        assertEquals(listOf("x") to 0, apply(emptyList(), plan))
        assertTrue(plan.startPlayback)
    }

    @Test
    fun `play next puts songs right after the current one in order`() {
        val plan = QueueCommands.playNext(ids("a", "b", "c"), current = 0, listOf(song("x"), song("y"))).value()

        assertEquals(listOf("a", "x", "y", "b", "c"), apply(listOf("a", "b", "c"), plan).first)
        assertEquals(listOf(QueueOp.Insert(1, listOf(song("x"), song("y")))), plan.ops) // one Media3 call
        assertTrue(!plan.startPlayback)
    }

    @Test
    fun `play next moves queued songs, from before or after the current one, instead of copying them`() {
        val queue = listOf("a", "b", "c", "d", "e")
        val plan = QueueCommands.playNext(ids(*queue.toTypedArray()), current = 2, listOf(song("e"), song("a"), song("x"))).value()

        assertEquals(listOf("b", "c", "e", "a", "x", "d"), apply(queue, plan).first)
    }

    @Test
    fun `play next and add leave the current song where it is`() {
        val queue = listOf("a", "b", "c")
        assertEquals(queue, apply(queue, QueueCommands.playNext(ids("a", "b", "c"), 1, listOf(song("b"))).value()).first)
        assertEquals(queue, apply(queue, QueueCommands.addToQueue(ids("a", "b", "c"), 1, listOf(song("b"))).value()).first)
    }

    @Test
    fun `add to queue appends new songs and moves queued ones to the end`() {
        val queue = listOf("a", "b", "c")
        val plan = QueueCommands.addToQueue(ids("a", "b", "c"), 0, listOf(song("x"), song("b"), song("x"), song("y"))).value()

        assertEquals(listOf("a", "c", "x", "b", "y"), apply(queue, plan).first)
        assertTrue(!plan.startPlayback)
    }

    @Test
    fun `adding to an empty queue prepares without playing`() {
        val plan = QueueCommands.addToQueue(emptyList(), null, listOf(song("a"), song("a"), song("b"))).value()

        assertEquals(listOf(QueueOp.Insert(0, listOf(song("a"), song("b")))), plan.ops)
        assertTrue(!plan.startPlayback)
        assertEquals(emptyList<QueueOp>(), QueueCommands.addToQueue(emptyList(), null, emptyList()).value().ops)
    }

    @Test
    fun `index checks accept only queue positions`() {
        assertEquals(null, QueueCommands.checkIndex(0, 1))
        assertTrue(QueueCommands.checkIndex(1, 1) is AppResult.Failure)
        assertTrue(QueueCommands.checkIndex(-1, 3) is AppResult.Failure)
        assertTrue(QueueCommands.checkIndex(0, 0) is AppResult.Failure)
    }

    @Test
    fun `repeat cycles off, all, one, off`() {
        assertEquals(RepeatMode.ALL, RepeatMode.OFF.next())
        assertEquals(RepeatMode.ONE, RepeatMode.ALL.next())
        assertEquals(RepeatMode.OFF, RepeatMode.ONE.next())
    }
}
