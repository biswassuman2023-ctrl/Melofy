package com.opentune.app.playback.state

import com.opentune.app.domain.model.SavedPlaybackState
import com.opentune.app.domain.model.SavedQueueEntry
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.playback.state.SavedQueueFixtures.SAVED_AT
import com.opentune.app.playback.state.SavedQueueFixtures.oldUri
import com.opentune.app.playback.state.SavedQueueFixtures.uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueSnapshotsTest {

    private fun item(id: String, address: String? = uri(id), duration: Long? = 200_000) =
        CapturedItem(id, address, "Song $id", "Artist", "Album", "https://img.test/$id.jpg", duration)

    private fun capture(
        items: List<CapturedItem>,
        current: Int = 0,
        position: Long = 0,
        shuffle: Boolean = false,
        order: List<Int> = items.indices.toList(),
        repeat: SavedRepeatMode = SavedRepeatMode.OFF,
    ) = PlayerCapture(items, current, position, shuffle, order, repeat)

    @Test
    fun `a capture becomes rows in playlist order and a state row`() {
        val snapshot = QueueSnapshots.of(capture(listOf(item("a"), item("b"), item("c")), current = 1, position = 12_345, repeat = SavedRepeatMode.ONE), SAVED_AT)

        assertEquals(listOf(0, 1, 2), snapshot.entries.map { it.position })
        assertEquals(listOf("a", "b", "c"), snapshot.entries.map { it.songId })
        assertEquals(
            SavedQueueEntry(1, "b", uri("b"), "Song b", "Artist", "Album", "https://img.test/b.jpg", 200_000, null),
            snapshot.entries[1],
        )
        assertEquals(
            SavedPlaybackState(SavedPlaybackState.FORMAT_VERSION, 3, 1, "b", 12_345, false, SavedRepeatMode.ONE, SAVED_AT),
            snapshot.state,
        )
    }

    @Test
    fun `song addresses are saved exactly as the player holds them`() {
        val long = uri("a")
        val old = oldUri("b")
        val snapshot = QueueSnapshots.of(capture(listOf(item("a", long), item("b", old))), SAVED_AT)
        assertEquals(listOf(long, old), snapshot.entries.map { it.songUri })
        assertTrue(long.contains("&t=")) // the match metadata travels along
    }

    @Test
    fun `shuffle ranks follow the player's shuffled order`() {
        val items = listOf(item("a"), item("b"), item("c"), item("d"))
        val snapshot = QueueSnapshots.of(capture(items, current = 2, shuffle = true, order = listOf(2, 0, 3, 1)), SAVED_AT)

        assertEquals(listOf(1, 3, 0, 2), snapshot.entries.map { it.shufflePosition })
        assertEquals(true, snapshot.state.shuffleEnabled)
    }

    @Test
    fun `no shuffle ranks when shuffle is off or the order is not a full permutation`() {
        val items = listOf(item("a"), item("b"))
        assertTrue(QueueSnapshots.of(capture(items, order = listOf(1, 0)), SAVED_AT).entries.all { it.shufflePosition == null })
        assertTrue(QueueSnapshots.of(capture(items, shuffle = true, order = listOf(1)), SAVED_AT).entries.all { it.shufflePosition == null })
    }

    @Test
    fun `an empty queue saves an empty, consistent state`() {
        val snapshot = QueueSnapshots.of(capture(emptyList(), current = 0, position = 5_000), SAVED_AT)

        assertTrue(snapshot.entries.isEmpty())
        assertEquals(0, snapshot.state.queueLength)
        assertNull(snapshot.state.currentSongId)
        assertEquals(0, snapshot.state.positionMs)
    }

    @Test
    fun `negative positions and durations and missing addresses are stored safely`() {
        val snapshot = QueueSnapshots.of(capture(listOf(item("a", address = null, duration = -1)), position = -40), SAVED_AT)

        assertEquals("", snapshot.entries.single().songUri) // dropped by the validator when restoring
        assertNull(snapshot.entries.single().durationMs)
        assertEquals(0, snapshot.state.positionMs)
    }

    @Test
    fun `a saved queue validates back to the same songs, current song, position and order`() {
        val items = listOf(item("a"), item("b"), item("c"))
        val snapshot = QueueSnapshots.of(capture(items, current = 1, position = 3_000, shuffle = true, order = listOf(1, 2, 0)), SAVED_AT)

        val plan = (SavedQueueValidator.validate(snapshot.toSavedQueue()) as QueueValidation.Restorable).plan

        assertEquals(snapshot.entries, plan.entries)
        assertEquals(1, plan.startIndex)
        assertEquals(3_000, plan.startPositionMs)
        assertEquals(listOf(1, 2, 0), plan.shuffleOrder)
    }

    @Test
    fun `only what is saved is captured`() {
        // PlayerCapture has no field for buffered position, playing or loading status, errors,
        // connection state or stream URLs: those stay transient by construction.
        val fields = PlayerCapture::class.java.declaredFields.map { it.name }.filterNot { it.startsWith("$") }.toSet()
        assertEquals(setOf("items", "currentIndex", "positionMs", "shuffleEnabled", "shuffledOrder", "repeatMode"), fields)
    }
}
