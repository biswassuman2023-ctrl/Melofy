package com.opentune.app.playback.controller

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.player.PlaybackProblem
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** Plain values read from a Media3 [Player] on its thread, so mapping them is pure and testable. */
data class PlayerSnapshot(
    val items: List<ItemSnapshot>,
    val currentIndex: Int,
    val playbackState: Int,
    val isPlaying: Boolean,
    val playWhenReady: Boolean,
    val positionMs: Long,
    val bufferedPositionMs: Long,
    val durationMs: Long,
    val shuffleEnabled: Boolean,
    val repeatMode: Int,
)

data class ItemSnapshot(
    val mediaId: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val artworkUrl: String?,
    val metadataDurationMs: Long?,
)

/**
 * Reads a player's state, and its songs only when they may have changed. The state is read twice a
 * second while a song plays, and reading 1,000 songs each time would cost most of a frame. Media3
 * gives a new [Timeline] for every change of the playlist, so the same one means the same songs.
 * Call on the player's application thread.
 */
internal class PlaybackStateReader {
    private var timeline: Timeline? = null
    private var items: List<ItemSnapshot> = emptyList()
    private var queue: List<QueueEntry> = emptyList()

    fun read(player: Player, connection: ConnectionStatus, problem: PlaybackProblem?): PlaybackState {
        val now = player.currentTimeline
        if (now !== timeline) {
            items = player.items()
            queue = items.toQueue()
            timeline = now
        }
        return player.snapshot(items).toPlaybackState(connection, problem, queue)
    }
}

private fun Player.items(): List<ItemSnapshot> = (0 until mediaItemCount).map { index ->
    val item = getMediaItemAt(index)
    val metadata = item.mediaMetadata
    ItemSnapshot(
        mediaId = item.mediaId,
        title = metadata.title?.toString(),
        artist = metadata.artist?.toString(),
        album = metadata.albumTitle?.toString(),
        artworkUrl = metadata.artworkUri?.toString(),
        metadataDurationMs = metadata.durationMs,
    )
}

private fun Player.snapshot(items: List<ItemSnapshot>) = PlayerSnapshot(
    items = items,
    currentIndex = currentMediaItemIndex,
    playbackState = playbackState,
    isPlaying = isPlaying,
    playWhenReady = playWhenReady,
    positionMs = currentPosition,
    bufferedPositionMs = bufferedPosition,
    durationMs = duration,
    shuffleEnabled = shuffleModeEnabled,
    repeatMode = repeatMode,
)

/**
 * Maps a snapshot to [PlaybackState]. Items with a blank media id (never accepted by the session)
 * are shown with a placeholder id so indices stay aligned with Media3's playlist. Unknown durations
 * ([C.TIME_UNSET]) become null, falling back to the current song's metadata duration.
 */
fun PlayerSnapshot.toPlaybackState(
    connection: ConnectionStatus,
    problem: PlaybackProblem?,
    queue: List<QueueEntry> = items.toQueue(),
): PlaybackState {
    val current = currentIndex.takeIf { queue.isNotEmpty() && it in queue.indices }
    return PlaybackState(
        connection = connection,
        queue = queue,
        currentIndex = current,
        status = when (playbackState) {
            Player.STATE_BUFFERING -> PlayerStatus.BUFFERING
            Player.STATE_READY -> PlayerStatus.READY
            Player.STATE_ENDED -> PlayerStatus.ENDED
            else -> PlayerStatus.IDLE
        },
        isPlaying = isPlaying,
        playWhenReady = playWhenReady,
        position = if (current == null) Duration.ZERO else positionMs.coerceAtLeast(0).milliseconds,
        bufferedPosition = if (current == null) Duration.ZERO else bufferedPositionMs.coerceAtLeast(0).milliseconds,
        duration = current?.let { durationMs.knownOrNull() ?: queue[it].duration },
        shuffleEnabled = shuffleEnabled,
        repeatMode = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            else -> RepeatMode.OFF
        },
        problem = problem,
    )
}

private fun List<ItemSnapshot>.toQueue() = mapIndexed { index, item -> item.toEntry(index) }

private fun ItemSnapshot.toEntry(index: Int) = QueueEntry(
    songId = SongId(mediaId.ifBlank { "unknown-$index" }),
    title = title?.takeIf { it.isNotBlank() } ?: mediaId.ifBlank { "Unknown" },
    artistLine = artist?.takeIf { it.isNotBlank() },
    album = album?.takeIf { it.isNotBlank() },
    artworkUrl = artworkUrl?.takeIf { it.isNotBlank() },
    duration = metadataDurationMs.knownOrNull(),
)

private fun Long?.knownOrNull(): Duration? =
    this?.takeIf { it != C.TIME_UNSET && it > 0 }?.milliseconds

/** Media3's repeat constant for [RepeatMode]. */
internal fun RepeatMode.toMedia3(): Int = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
}
