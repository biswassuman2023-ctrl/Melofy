package com.opentune.app.playback.controller

import androidx.media3.common.C
import androidx.media3.common.Player
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.player.PlaybackProblem
import com.opentune.app.playback.player.PlaybackProblemKind
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerSnapshotTest {

    private fun item(id: String, durationMs: Long? = null) =
        ItemSnapshot(id, "Title $id", "Artist", "Album", "https://img.test/$id", durationMs)

    private fun snapshot(
        items: List<ItemSnapshot> = listOf(item("a", 200_000), item("b")),
        currentIndex: Int = 0,
        state: Int = Player.STATE_READY,
        durationMs: Long = 180_000,
        repeat: Int = Player.REPEAT_MODE_OFF,
    ) = PlayerSnapshot(items, currentIndex, state, isPlaying = true, playWhenReady = true, positionMs = 1_500,
        bufferedPositionMs = 9_000, durationMs = durationMs, shuffleEnabled = true, repeatMode = repeat)

    @Test
    fun `a playing snapshot maps every field`() {
        val problem = PlaybackProblem(SongId("z"), PlaybackProblemKind.NETWORK, null, true, 2001)
        val state = snapshot().toPlaybackState(ConnectionStatus.CONNECTED, problem)

        assertEquals(listOf(SongId("a"), SongId("b")), state.queue.map { it.songId })
        assertEquals(QueueEntry(SongId("a"), "Title a", "Artist", "Album", "https://img.test/a", 200.seconds), state.queue[0])
        assertEquals(0, state.currentIndex)
        assertEquals(SongId("a"), state.currentEntry?.songId)
        assertEquals(PlayerStatus.READY, state.status)
        assertEquals(1_500.milliseconds, state.position)
        assertEquals(9.seconds, state.bufferedPosition)
        assertEquals(180.seconds, state.duration)
        assertEquals(true, state.shuffleEnabled)
        assertEquals(problem, state.problem)
        assertEquals(ConnectionStatus.CONNECTED, state.connection)
    }

    @Test
    fun `an unknown player duration falls back to the song's metadata, else null`() {
        assertEquals(200.seconds, snapshot(durationMs = C.TIME_UNSET).toPlaybackState(ConnectionStatus.CONNECTED, null).duration)
        assertNull(snapshot(currentIndex = 1, durationMs = C.TIME_UNSET).toPlaybackState(ConnectionStatus.CONNECTED, null).duration)
        assertNull(snapshot().toPlaybackState(ConnectionStatus.CONNECTED, null).queue[1].duration)
    }

    @Test
    fun `an empty queue has no current song, position or duration`() {
        val state = snapshot(items = emptyList(), currentIndex = 0, state = Player.STATE_IDLE)
            .toPlaybackState(ConnectionStatus.CONNECTED, null)

        assertEquals(emptyList<QueueEntry>(), state.queue)
        assertNull(state.currentIndex)
        assertNull(state.currentEntry)
        assertEquals(Duration.ZERO, state.position)
        assertNull(state.duration)
        assertEquals(PlayerStatus.IDLE, state.status)
    }

    @Test
    fun `player states and repeat modes map to their names`() {
        assertEquals(PlayerStatus.BUFFERING, snapshot(state = Player.STATE_BUFFERING).toPlaybackState(ConnectionStatus.CONNECTED, null).status)
        assertEquals(PlayerStatus.ENDED, snapshot(state = Player.STATE_ENDED).toPlaybackState(ConnectionStatus.CONNECTED, null).status)
        assertEquals(RepeatMode.ONE, snapshot(repeat = Player.REPEAT_MODE_ONE).toPlaybackState(ConnectionStatus.CONNECTED, null).repeatMode)
        assertEquals(RepeatMode.ALL, snapshot(repeat = Player.REPEAT_MODE_ALL).toPlaybackState(ConnectionStatus.CONNECTED, null).repeatMode)
        RepeatMode.entries.forEach { mode ->
            assertEquals(mode, snapshot(repeat = mode.toMedia3()).toPlaybackState(ConnectionStatus.CONNECTED, null).repeatMode)
        }
    }

    @Test
    fun `blank metadata falls back without breaking queue positions`() {
        val state = snapshot(items = listOf(ItemSnapshot("", null, " ", null, null, null), item("b")))
            .toPlaybackState(ConnectionStatus.CONNECTED, null)

        assertEquals(2, state.queue.size)
        assertNull(state.queue[0].artistLine)
        assertEquals(SongId("b"), state.queue[1].songId)
    }
}
