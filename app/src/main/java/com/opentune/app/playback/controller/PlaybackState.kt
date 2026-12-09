package com.opentune.app.playback.controller

import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.player.PlaybackProblem
import kotlin.time.Duration

/**
 * Everything the UI needs about playback, rebuilt from Media3's player on every change
 * ([PlayerSnapshot.toPlaybackState]). [queue] is in playlist order, never shuffled order.
 */
data class PlaybackState(
    val connection: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val queue: List<QueueEntry> = emptyList(),
    /** Index into [queue]; null when the queue is empty. */
    val currentIndex: Int? = null,
    val status: PlayerStatus = PlayerStatus.IDLE,
    val isPlaying: Boolean = false,
    /** Whether the user wants playback (it may still be buffering or stopped by an error). */
    val playWhenReady: Boolean = false,
    val position: Duration = Duration.ZERO,
    val bufferedPosition: Duration = Duration.ZERO,
    /** Null when unknown (neither the player nor the song's metadata knows it). */
    val duration: Duration? = null,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    /** The last problem the service reported, if any (see `PlaybackServiceEvents.lastProblem`). */
    val problem: PlaybackProblem? = null,
) {
    val currentEntry: QueueEntry? get() = currentIndex?.let(queue::getOrNull)
}

/** One queue item as the UI shows it. Song ids are unique in the queue (D-3F-1). */
data class QueueEntry(
    val songId: SongId,
    val title: String,
    val artistLine: String?,
    val album: String?,
    val artworkUrl: String?,
    val duration: Duration?,
)

enum class ConnectionStatus { DISCONNECTED, CONNECTING, CONNECTED }

/** Media3's player state, without its integer constants. */
enum class PlayerStatus { IDLE, BUFFERING, READY, ENDED }

enum class RepeatMode {
    OFF,
    ONE,
    ALL,
    ;

    /** OFF → ALL → ONE → OFF (D-3F-6). */
    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}
