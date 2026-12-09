package com.opentune.app.playback.state

import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.playback.state.SavedQueueFixtures.entry
import com.opentune.app.playback.state.SavedQueueFixtures.oldUri
import com.opentune.app.playback.state.SavedQueueFixtures.queue
import com.opentune.app.playback.state.SavedQueueFixtures.state
import com.opentune.app.playback.state.SavedQueueFixtures.uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedQueueValidatorTest {

    private fun plan(saved: SavedQueue?): RestorePlan {
        val result = SavedQueueValidator.validate(saved)
        assertTrue("expected a restorable queue, got $result", result is QueueValidation.Restorable)
        return (result as QueueValidation.Restorable).plan
    }

    private fun RestorePlan.ids() = entries.map { it.songId }

    @Test
    fun `nothing saved and an impossible format version restore nothing`() {
        assertEquals(QueueValidation.NothingSaved, SavedQueueValidator.validate(null))
        val broken = queue("a").let { it.copy(state = it.state.copy(formatVersion = 0)) }
        assertEquals(QueueValidation.NothingSaved, SavedQueueValidator.validate(broken))
    }

    @Test
    fun `a newer format is left alone`() {
        val newer = queue("a", "b").let { it.copy(state = it.state.copy(formatVersion = 2)) }
        assertEquals(QueueValidation.NewerFormat(2), SavedQueueValidator.validate(newer))
    }

    @Test
    fun `an empty saved queue restores no songs`() {
        assertEquals(QueueValidation.Empty(0), SavedQueueValidator.validate(SavedQueue(emptyList(), state(0))))
    }

    @Test
    fun `a valid queue is restored exactly`() {
        val plan = plan(queue("a", "b", "c", current = "b", positionMs = 42_000))

        assertEquals(listOf("a", "b", "c"), plan.ids())
        assertEquals(1, plan.startIndex)
        assertEquals(42_000, plan.startPositionMs)
        assertTrue(plan.currentKept)
        assertEquals(0, plan.droppedRows)
        assertFalse(plan.shuffleEnabled)
        assertNull(plan.shuffleOrder)
        assertEquals(SavedRepeatMode.OFF, plan.repeatMode)
    }

    @Test
    fun `old song addresses without match metadata still restore and are kept as saved`() {
        val old = oldUri("a")
        val plan = plan(SavedQueue(listOf(entry("a", 0, uri = old)), state(1, currentSongId = "a")))
        assertEquals(old, plan.entries.single().songUri)
    }

    @Test
    fun `malformed addresses, mismatched ids and blank ids are dropped and the rest restored`() {
        val rows = listOf(
            entry("a", 0),
            entry("b", 1, uri = "https://cdn.test/b.mp3"),
            entry("c", 2, uri = uri("other")),
            entry(" ", 3, uri = uri("x")),
            entry("d", 4, uri = "opentune://song/d?ref=bad"),
            entry("e", 5),
        )
        val plan = plan(SavedQueue(rows, state(6, currentIndex = 5, currentSongId = "e", positionMs = 5_000)))

        assertEquals(listOf("a", "e"), plan.ids())
        assertEquals(4, plan.droppedRows)
        assertEquals(1, plan.startIndex)
        assertEquals(5_000, plan.startPositionMs)
    }

    @Test
    fun `duplicate song ids keep the first valid copy`() {
        val rows = listOf(entry("a", 0), entry("b", 1), entry("a", 2), entry("c", 3))
        val plan = plan(SavedQueue(rows, state(4, currentIndex = 2, currentSongId = "a")))

        assertEquals(listOf("a", "b", "c"), plan.ids())
        assertEquals(1, plan.droppedRows)
        assertEquals(0, plan.startIndex) // the current id is found in its first copy
    }

    @Test
    fun `gaps and a wrong queue length are tolerated in position order`() {
        val rows = listOf(entry("c", 7), entry("a", 0), entry("b", 3))
        val plan = plan(SavedQueue(rows, state(length = 10, currentIndex = 3, currentSongId = "b", positionMs = 1_000)))

        assertEquals(listOf("a", "b", "c"), plan.ids())
        assertEquals(1, plan.startIndex)
        assertEquals(1_000, plan.startPositionMs)
    }

    @Test
    fun `the current song is found by id first, then by index`() {
        val byId = plan(SavedQueue(listOf(entry("a", 0), entry("b", 1)), state(2, currentIndex = 0, currentSongId = "b")))
        assertEquals(1, byId.startIndex)

        val byIndex = plan(SavedQueue(listOf(entry("a", 0), entry("b", 1)), state(2, currentIndex = 1, currentSongId = null, positionMs = 9)))
        assertEquals(1, byIndex.startIndex)
        assertEquals(9, byIndex.startPositionMs)
    }

    @Test
    fun `a dropped current song gives way to the next valid song at position zero`() {
        val rows = listOf(entry("a", 0), entry("b", 1, uri = "broken"), entry("c", 2), entry("d", 3))
        val plan = plan(SavedQueue(rows, state(4, currentIndex = 1, currentSongId = "b", positionMs = 30_000)))

        assertEquals(listOf("a", "c", "d"), plan.ids())
        assertEquals(1, plan.startIndex) // c
        assertEquals(0, plan.startPositionMs)
        assertFalse(plan.currentKept)

        val lastDropped = plan(SavedQueue(listOf(entry("a", 0), entry("z", 1, uri = "broken")), state(2, 1, "z", 5)))
        assertEquals(0, lastDropped.startIndex) // no later song: the first one
        assertEquals(0, lastDropped.startPositionMs)

        val missingRow = plan(SavedQueue(listOf(entry("a", 0), entry("c", 2)), state(3, currentIndex = 1, currentSongId = "b", positionMs = 5)))
        assertEquals(1, missingRow.startIndex)
        assertEquals(0, missingRow.startPositionMs)
    }

    @Test
    fun `out of range positions and durations are made safe`() {
        val negative = plan(queue("a", positionMs = -5))
        assertEquals(0, negative.startPositionMs)

        val beyond = plan(queue("a", positionMs = 200_001)) // duration 200 s
        assertEquals(0, beyond.startPositionMs)

        val atEnd = plan(queue("a", positionMs = 200_000))
        assertEquals(200_000, atEnd.startPositionMs)

        val unknownDuration = plan(SavedQueue(listOf(entry("a", 0, durationMs = -1)), state(1, 0, "a", 999_999)))
        assertNull(unknownDuration.entries.single().durationMs)
        assertEquals(999_999, unknownDuration.startPositionMs)
    }

    @Test
    fun `unknown repeat names read as OFF and known ones are kept`() {
        assertEquals(SavedRepeatMode.OFF, SavedRepeatMode.fromName("SOMETIMES"))
        assertEquals(SavedRepeatMode.OFF, SavedRepeatMode.fromName(null))
        assertEquals(SavedRepeatMode.ONE, SavedRepeatMode.fromName("ONE"))
        val plan = plan(queue("a").let { it.copy(state = it.state.copy(repeatMode = SavedRepeatMode.ALL)) })
        assertEquals(SavedRepeatMode.ALL, plan.repeatMode)
    }

    @Test
    fun `a complete shuffle order is restored exactly`() {
        val rows = listOf(entry("a", 0, shuffle = 2), entry("b", 1, shuffle = 0), entry("c", 2, shuffle = 3), entry("d", 3, shuffle = 1))
        val plan = plan(SavedQueue(rows, state(4, 1, "b", shuffle = true)))

        assertTrue(plan.shuffleEnabled)
        assertEquals(listOf(1, 3, 0, 2), plan.shuffleOrder) // b, d, a, c
    }

    @Test
    fun `a partial shuffle order keeps its relative order and adds the rest in playlist order`() {
        val rows = listOf(
            entry("a", 0, shuffle = 4),
            entry("b", 1, shuffle = null),
            entry("c", 2, shuffle = 1),
            entry("d", 3, uri = "broken", shuffle = 0),
            entry("e", 4, shuffle = 1), // duplicate rank: playlist order breaks the tie
            entry("f", 5, shuffle = null),
        )
        val plan = plan(SavedQueue(rows, state(6, 2, "c", shuffle = true)))

        assertEquals(listOf("a", "b", "c", "e", "f"), plan.ids())
        assertEquals(listOf(2, 3, 0, 1, 4), plan.shuffleOrder) // c, e, a, then b, f
    }

    @Test
    fun `missing shuffle ranks or shuffle off give no saved order`() {
        val noRanks = plan(queue("a", "b").let { it.copy(state = it.state.copy(shuffleEnabled = true)) })
        assertTrue(noRanks.shuffleEnabled)
        assertNull(noRanks.shuffleOrder)

        val off = plan(SavedQueue(listOf(entry("a", 0, shuffle = 1), entry("b", 1, shuffle = 0)), state(2)))
        assertNull(off.shuffleOrder)
    }

    @Test
    fun `a queue whose rows are all invalid restores no songs`() {
        val rows = listOf(entry("a", 0, uri = "x"), entry("b", 1, uri = "y"))
        assertEquals(QueueValidation.Empty(2), SavedQueueValidator.validate(SavedQueue(rows, state(2))))
    }
}
