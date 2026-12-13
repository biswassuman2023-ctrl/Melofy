package com.opentune.app.testing

import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.controller.QueueEntry
import com.opentune.app.playback.player.PlaybackProblem
import com.opentune.app.playback.player.PlaybackProblemKind
import kotlin.time.Duration.Companion.minutes

/** What a player that is playing the first of some songs reports. */
object UiFixtures {
    val nightBus = entry("bus", "Night Bus Home", "Low Signal")
    val hollow = entry("hollow", "Hollow", "Idris")

    fun entry(id: String, title: String, artist: String?, cover: String? = null) =
        QueueEntry(SongId(id), title, artist, album = null, artworkUrl = cover, duration = 4.minutes)

    fun playing(vararg songs: QueueEntry = arrayOf(nightBus, hollow), index: Int = 0) = PlaybackState(
        connection = ConnectionStatus.CONNECTED,
        queue = songs.toList(),
        currentIndex = index,
        status = PlayerStatus.READY,
        isPlaying = true,
        playWhenReady = true,
        position = 1.minutes,
        duration = 4.minutes,
    )

    fun paused(vararg songs: QueueEntry = arrayOf(nightBus, hollow), index: Int = 0) =
        playing(*songs, index = index).copy(isPlaying = false, playWhenReady = false)

    fun nothingQueued() = PlaybackState(connection = ConnectionStatus.CONNECTED)

    fun problem(song: QueueEntry, occurrence: Long, stopped: Boolean) = PlaybackProblem(
        songId = song.songId,
        kind = if (stopped) PlaybackProblemKind.NETWORK else PlaybackProblemKind.SONG_UNAVAILABLE,
        failure = null,
        stoppedPlayback = stopped,
        errorCode = 0,
        occurrence = occurrence,
    )
}
