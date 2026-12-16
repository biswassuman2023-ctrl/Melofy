package com.opentune.app.testing

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.PlaybackController
import com.opentune.app.playback.controller.PlaybackMoment
import com.opentune.app.playback.controller.PlaybackState
import kotlin.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow

/** A player that shows whatever a test puts in [state], plays nothing, remembers its [commands] and gives each the [answer]. */
class FakePlaybackController : PlaybackController {
    override val state = MutableStateFlow(PlaybackState())
    val commands = mutableListOf<String>()

    /** What [moment] answers when a test wants more than [state] says. */
    var now: PlaybackMoment? = null

    override fun moment(): PlaybackMoment = now ?: state.value.let { PlaybackMoment(it.currentEntry?.songId, it.position, it.isPlaying) }

    /** What every command answers. */
    var answer: AppResult<Unit> = AppResult.Success(Unit)

    override suspend fun play(songs: List<Song>, startIndex: Int) = did("play ${songs.map { it.id }} from $startIndex")

    override suspend fun playNow(song: Song) = did("playNow ${song.id}")

    override suspend fun playNext(songs: List<Song>) = did("playNext ${songs.map { it.id }}")

    override suspend fun addToQueue(songs: List<Song>) = did("addToQueue ${songs.map { it.id }}")

    override suspend fun skipToQueueItem(songId: SongId) = did("skipToQueueItem $songId")

    override suspend fun remove(songId: SongId) = did("remove $songId")

    override suspend fun move(songId: SongId, after: SongId?) = did("move $songId after $after")

    override suspend fun clearQueue() = did("clearQueue")

    override suspend fun playPause() = did("playPause")

    override suspend fun seekTo(position: Duration) = did("seekTo $position")

    override suspend fun skipToNext() = did("skipToNext")

    override suspend fun skipToPrevious() = did("skipToPrevious")

    override suspend fun setShuffle(enabled: Boolean) = did("setShuffle $enabled")

    override suspend fun cycleRepeat() = did("cycleRepeat")

    private fun did(command: String): AppResult<Unit> {
        synchronized(commands) { commands += command }
        return answer
    }
}
