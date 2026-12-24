package com.opentune.app.ui.feature.player

import androidx.compose.runtime.Immutable
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.controller.QueueEntry
import com.opentune.app.playback.controller.RepeatMode
import kotlin.time.Duration

/** What the app shows of the player. The position is kept apart ([PlayerProgress]): it changes all the time. */
@Immutable
data class PlayerUiState(
    /** Null when nothing is queued. */
    val song: PlayerSong? = null,
    val activity: PlayerActivity = PlayerActivity.PAUSED,
    val canSkipNext: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    /** What follows the current song; null when nothing is queued. */
    val upNext: UpNext? = null,
    /** Where the playing song was started from; null when that isn't known. */
    val playingFrom: PlayingFrom? = null,
)

@Immutable
data class PlayerSong(
    val id: SongId,
    val title: String,
    val artist: String?,
    val coverUrl: String?,
    val album: String? = null,
    /** Null when unknown. */
    val duration: Duration? = null,
)

/** What the library would keep of the song. */
fun PlayerSong.details() = SongDetails(id, title, artist, album, coverUrl, duration)

enum class PlayerActivity {
    /** Pressing play starts it, or starts it again. */
    PAUSED,
    PLAYING,

    /** It will play as soon as there is something to hear. */
    WAITING,

    /** A problem stopped it on this song; pressing play tries again. */
    STOPPED,
}

/**
 * The song after this one, as far as Melofy knows it. While shuffled it doesn't: the queue is known
 * only in list order, so nothing is claimed about what plays next.
 */
@Immutable
sealed interface UpNext {
    data class Next(val title: String, val artist: String?, val coverUrl: String?) : UpNext

    data class Shuffled(val songs: Int) : UpNext

    /** Nothing follows: the queue ends with this song. */
    data object LastSong : UpNext
}

/** [hidden] is a song taken out of the queue on screen whose removal can still be undone. */
fun PlaybackState.toPlayerUiState(hidden: SongId? = null): PlayerUiState {
    val entry = currentEntry ?: return PlayerUiState()
    val index = currentIndex ?: 0
    return PlayerUiState(
        song = PlayerSong(entry.songId, entry.title, entry.artistLine, entry.artworkUrl, entry.album, entry.duration),
        activity = activity(),
        // Repeat ONE doesn't count: Next goes to the next song in the queue, and after the last there is none.
        canSkipNext = index < queue.lastIndex || shuffleEnabled || repeatMode == RepeatMode.ALL,
        shuffle = shuffleEnabled,
        repeat = repeatMode,
        upNext = upNext(index, hidden),
    )
}

private fun PlaybackState.upNext(index: Int, hidden: SongId?): UpNext {
    if (shuffleEnabled) return UpNext.Shuffled(queue.count { it.songId != hidden })
    val after = queue.drop(index + 1).filter { it.songId != hidden }
    val before = queue.take(index).filter { it.songId != hidden }
    val next = when {
        after.isNotEmpty() -> after.first()
        repeatMode == RepeatMode.ALL -> before.firstOrNull()
        else -> null
    }
    return next?.toUpNext() ?: UpNext.LastSong
}

private fun QueueEntry.toUpNext() = UpNext.Next(title, artistLine, artworkUrl)

private fun PlaybackState.activity(): PlayerActivity = when (status) {
    PlayerStatus.BUFFERING -> if (playWhenReady) PlayerActivity.WAITING else PlayerActivity.PAUSED
    PlayerStatus.READY -> if (playWhenReady) PlayerActivity.PLAYING else PlayerActivity.PAUSED
    PlayerStatus.IDLE -> if (stoppedHere) PlayerActivity.STOPPED else PlayerActivity.PAUSED
    PlayerStatus.ENDED -> PlayerActivity.PAUSED
}

private val PlaybackState.stoppedHere: Boolean
    get() = problem != null && problem.stoppedPlayback && problem.songId == currentEntry?.songId
