package com.opentune.app.ui.feature.queue

import androidx.compose.runtime.Immutable
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.QueueEntry
import com.opentune.app.playback.controller.RepeatMode
import kotlin.time.Duration

/**
 * The queue as the queue sheet shows it: the playing song, the songs placed before it and the songs
 * after it, all in the queue's own order. Playback's queue is the only truth; this is a view of it,
 * with at most two things of the screen's own laid over it: a removal still waiting to be undone
 * ([removing], left out of the lists) and a move that playback hasn't confirmed yet.
 *
 * While shuffled, Melofy knows the queue's order but not the order shuffle will play it in, so
 * [earlier] is empty and [upcoming] holds every other song in queue order.
 */
@Immutable
data class QueueUiState(
    val current: QueueSong? = null,
    val earlier: List<QueueSong> = emptyList(),
    val upcoming: List<QueueSong> = emptyList(),
    val shuffled: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    /** Every song still queued, the playing one included: what Clear queue would remove. */
    val songs: Int = 0,
    val status: QueueStatus = QueueStatus.READY,
) {
    /**
     * Whether songs can be moved: not while shuffled, and not while playback is out of reach. An
     * edit waiting for its answer doesn't stop the next: playback applies them in order.
     */
    val canRearrange: Boolean get() = !shuffled && status != QueueStatus.CONNECTING

    /** After the last song, nothing plays: shown as the queue's end. */
    val endsHere: Boolean get() = !shuffled && upcoming.isEmpty() && repeat != RepeatMode.ALL
}

@Immutable
data class QueueSong(
    val id: SongId,
    val title: String,
    val artist: String?,
    val coverUrl: String?,
    val duration: Duration?,
)

enum class QueueStatus {
    READY,

    /** Melofy is reaching playback again; the last queue it saw is shown and edits wait. */
    CONNECTING,

    /** An edit has been sent and playback hasn't answered yet. */
    UPDATING,
}

fun QueueEntry.toQueueSong() = QueueSong(songId, title, artistLine, artworkUrl, duration)

/**
 * The sheet's view of [state]. [hidden] is a song whose removal waits to be undone. [order], when
 * not null, is the queue's order after a move playback hasn't confirmed yet, by song id; songs it
 * doesn't name keep their places after the ones it does.
 */
fun queueOf(state: PlaybackState, hidden: SongId? = null, order: List<SongId>? = null, updating: Boolean = false): QueueUiState {
    val entries = state.queue.reorderedBy(order)
    val current = state.currentEntry ?: return QueueUiState(status = state.status(updating))
    val at = entries.indexOfFirst { it.songId == current.songId }
    val shown = { list: List<QueueEntry> -> list.filter { it.songId != hidden }.map { it.toQueueSong() } }
    return QueueUiState(
        current = current.toQueueSong(),
        earlier = if (state.shuffleEnabled) emptyList() else shown(entries.take(at)),
        upcoming = if (state.shuffleEnabled) shown(entries.filterIndexed { index, _ -> index != at }) else shown(entries.drop(at + 1)),
        shuffled = state.shuffleEnabled,
        repeat = state.repeatMode,
        songs = entries.count { it.songId != hidden },
        status = state.status(updating),
    )
}

private fun PlaybackState.status(updating: Boolean): QueueStatus = when {
    connection != ConnectionStatus.CONNECTED -> QueueStatus.CONNECTING
    updating -> QueueStatus.UPDATING
    else -> QueueStatus.READY
}

private fun List<QueueEntry>.reorderedBy(order: List<SongId>?): List<QueueEntry> {
    if (order == null) return this
    val byId = associateBy { it.songId }
    val named = order.mapNotNull(byId::get)
    val rest = filter { it.songId !in order }
    return named + rest
}

/** Where a move puts a song: right after [after], or at the very front when it is null. */
data class QueueMove(val song: SongId, val after: SongId?, val order: List<SongId>)

/**
 * Moves [song] to [to] within [region] (the earlier songs, or the songs to come), never across the
 * playing song. [regionStartsAfter] is what the region's first place follows: the playing song for
 * the songs to come, nothing (the queue's front) for the earlier ones. [queue] is the whole queue
 * in order, by id. Null when the song isn't in the region or wouldn't move.
 */
fun moveWithin(
    queue: List<SongId>,
    region: List<SongId>,
    regionStartsAfter: SongId?,
    song: SongId,
    to: Int,
): QueueMove? {
    val from = region.indexOf(song)
    if (from < 0) return null
    val others = region - song
    val place = to.coerceIn(0, others.size)
    if (place == from) return null
    val after = if (place == 0) regionStartsAfter else others[place - 1]
    val order = (queue - song).toMutableList().apply {
        add(if (after == null) 0 else indexOf(after) + 1, song)
    }
    return QueueMove(song, after, order)
}
