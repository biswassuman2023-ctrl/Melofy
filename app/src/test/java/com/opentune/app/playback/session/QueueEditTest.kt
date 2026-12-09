package com.opentune.app.playback.session

import com.opentune.app.domain.model.SongId
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueEditTest {

    private fun id(value: String) = SongId(value)
    private fun queue(vararg ids: String) = ids.map(::id)
    private fun remove(song: String) = QueueEdit.Remove(id(song))
    private fun move(song: String, after: String?) = QueueEdit.Move(id(song), after?.let(::id))

    /** Applies the step as Media3 would. */
    private fun List<SongId>.after(step: QueueEditStep): List<SongId> = toMutableList().also { list ->
        when (step) {
            is QueueEditStep.Remove -> list.removeAt(step.index)
            is QueueEditStep.Move -> list.add(step.to, list.removeAt(step.from))
            is QueueEditStep.SkipTo,
            QueueEditStep.InPlace, QueueEditStep.NotFound -> Unit
        }
    }

    @Test
    fun `remove finds the song wherever it is now`() {
        assertEquals(QueueEditStep.Remove(1), stepFor(queue("a", "b", "c"), remove("b")))
        assertEquals(QueueEditStep.Remove(2), stepFor(queue("c", "a", "b"), remove("b")))
    }

    @Test
    fun `skip to finds the song wherever it is now`() {
        assertEquals(QueueEditStep.SkipTo(2), stepFor(queue("c", "a", "b"), QueueEdit.SkipTo(id("b"))))
        assertEquals(QueueEditStep.NotFound, stepFor(queue("a"), QueueEdit.SkipTo(id("gone"))))
    }

    @Test
    fun `a song that is not in the queue is never replaced by another`() {
        assertEquals(QueueEditStep.NotFound, stepFor(queue("a", "b"), remove("gone")))
        assertEquals(QueueEditStep.NotFound, stepFor(queue("a", "b"), move("gone", after = "a")))
        assertEquals(QueueEditStep.NotFound, stepFor(queue("a", "b"), move("gone", after = null)))
        assertEquals(QueueEditStep.NotFound, stepFor(queue("a", "b"), move("a", after = "gone")))
        assertEquals(QueueEditStep.NotFound, stepFor(emptyList(), remove("a")))
    }

    @Test
    fun `a song cannot go after itself`() {
        assertEquals(QueueEditStep.NotFound, stepFor(queue("a", "b"), move("a", after = "a")))
    }

    @Test
    fun `move goes right after the named song in both directions and to the front`() {
        assertEquals(QueueEditStep.Move(0, 2), stepFor(queue("a", "b", "c", "d"), move("a", after = "c")))
        assertEquals(QueueEditStep.Move(3, 1), stepFor(queue("a", "b", "c", "d"), move("d", after = "a")))
        assertEquals(QueueEditStep.Move(2, 0), stepFor(queue("a", "b", "c", "d"), move("c", after = null)))
        assertEquals(QueueEditStep.Move(0, 3), stepFor(queue("a", "b", "c", "d"), move("a", after = "d")))
    }

    @Test
    fun `a song already in place is left alone`() {
        assertEquals(QueueEditStep.InPlace, stepFor(queue("a", "b"), move("b", after = "a")))
        assertEquals(QueueEditStep.InPlace, stepFor(queue("a", "b"), move("a", after = null)))
    }

    @Test
    fun `should the queue ever hold a song twice the first copy is used`() {
        assertEquals(QueueEditStep.Remove(0), stepFor(queue("a", "b", "a"), remove("a")))
    }

    @Test
    fun `any sequence of edits moves only the named songs`() {
        val random = Random(4_100)
        var queue = ('a'..'h').map { id(it.toString()) }
        repeat(2_000) {
            val song = queue.random(random)
            val edit = if (random.nextInt(10) == 0 && queue.size > 3) {
                QueueEdit.Remove(song)
            } else {
                QueueEdit.Move(song, if (random.nextInt(4) == 0) null else (queue - song).random(random))
            }
            val result = queue.after(stepFor(queue, edit))

            assertEquals("others kept their order ($edit on $queue)", queue - song, result - song)
            if (edit is QueueEdit.Move) {
                assertEquals(queue.size, result.size)
                assertEquals(edit.after, result.getOrNull(result.indexOf(song) - 1))
            } else {
                assertEquals(queue.size - 1, result.size)
            }
            queue = if (result.size < 4) ('a'..'h').map { id(it.toString()) } else result
        }
    }
}
