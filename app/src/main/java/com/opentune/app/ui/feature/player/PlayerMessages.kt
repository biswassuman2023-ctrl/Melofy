package com.opentune.app.ui.feature.player

import android.content.res.Resources
import com.opentune.app.R
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.player.PlaybackProblem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

/** Edits of the queue from its sheet. */
enum class QueueEdit { PLAY, MOVE, REMOVE }

/** Something about the player the user should be told once. */
sealed interface PlayerMessage {
    /** The song's name, or null when it has left the queue. */
    val title: String?

    data class Skipped(override val title: String?) : PlayerMessage

    data class Stopped(override val title: String?) : PlayerMessage

    /** Playback refused an edit of the queue; the queue is as playback has it. */
    data class QueueEditFailed(val edit: QueueEdit, override val title: String?) : PlayerMessage

    /** Android's output picker wouldn't open. */
    data object NoOutputPicker : PlayerMessage {
        override val title: String? = null
    }
}

fun PlayerMessage.text(resources: Resources): String = when (this) {
    is PlayerMessage.Skipped -> resources.getString(R.string.message_song_skipped, name(resources))
    is PlayerMessage.Stopped -> resources.getString(R.string.message_playback_stopped, name(resources))
    PlayerMessage.NoOutputPicker -> resources.getString(R.string.message_no_output_picker)
    is PlayerMessage.QueueEditFailed -> resources.getString(
        when (edit) {
            QueueEdit.PLAY -> R.string.message_queue_play_failed
            QueueEdit.MOVE -> R.string.message_queue_move_failed
            QueueEdit.REMOVE -> R.string.message_queue_remove_failed
        },
        name(resources),
    )
}

private fun PlayerMessage.name(resources: Resources): String = title ?: resources.getString(R.string.message_unknown_song)

/**
 * The problems that come up while this is collected, each once. One that was already there (from
 * before the app was opened, perhaps hours ago) is left out.
 */
fun StateFlow<PlaybackState>.problemMessages(): Flow<PlayerMessage> = flow {
    var lastTold = value.problem?.occurrence ?: 0
    collect { state ->
        val problem = state.problem ?: return@collect
        if (problem.occurrence > lastTold) {
            lastTold = problem.occurrence
            emit(state.messageFor(problem))
        }
    }
}

private fun PlaybackState.messageFor(problem: PlaybackProblem): PlayerMessage {
    val title = queue.firstOrNull { it.songId == problem.songId }?.title
    return if (problem.stoppedPlayback) PlayerMessage.Stopped(title) else PlayerMessage.Skipped(title)
}
