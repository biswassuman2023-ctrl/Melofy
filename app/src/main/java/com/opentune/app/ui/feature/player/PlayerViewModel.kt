package com.opentune.app.ui.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.PlaybackController
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.output.AudioOutput
import com.opentune.app.playback.output.MediaVolume
import com.opentune.app.playback.output.NoMediaVolume
import com.opentune.app.playback.output.OutputDevice
import com.opentune.app.playback.sound.PlaybackSound
import com.opentune.app.ui.feature.queue.QueueMove
import com.opentune.app.ui.feature.queue.QueueSong
import com.opentune.app.ui.feature.queue.QueueUiState
import com.opentune.app.ui.feature.queue.queueOf
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverLightSource
import com.opentune.app.ui.light.coverLights
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The player, for the whole app: there is one, and it belongs to the activity. */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val controller: PlaybackController,
    covers: CoverLightSource,
    private val output: AudioOutput,
    /** The playing file's real format, and the sleep timer. */
    val sound: PlaybackSound,
    private val volume: MediaVolume = NoMediaVolume,
    private val origins: PlaybackOrigins = PlaybackOrigins(),
) : ViewModel() {

    private val told = Channel<PlayerMessage>(Channel.BUFFERED)

    /** A song taken out of the queue on screen, removed from playback only once Undo has passed. */
    private val removing = MutableStateFlow<QueueSong?>(null)

    /** The queue's order after a move playback hasn't confirmed yet. */
    private val moving = MutableStateFlow<List<SongId>?>(null)

    /** Edits sent to playback and not answered yet. */
    private val editing = MutableStateFlow(0)

    val ui: StateFlow<PlayerUiState> =
        controller.state.sinceConnected()
            .onEach(::removeBeforeItPlays)
            .combine(removing) { state, hidden -> state.toPlayerUiState(hidden?.id) }
            .combine(origins.origin) { ui, origin -> ui.copy(playingFrom = origins.placeOf(ui.song?.id, origin)) }
            .shownAs(PlayerUiState())

    /** The queue sheet's view of playback's queue. */
    val queue: StateFlow<QueueUiState> =
        combine(controller.state.withLastQueue().distinctUntilChanged(::sameQueue), removing, moving, editing) { state, hidden, order, edits ->
            queueOf(state, hidden?.id, order, updating = edits > 0)
        }.shownAs(QueueUiState())

    /** The song whose removal can still be undone, while its message is on screen. */
    val removal: StateFlow<QueueSong?> = removing.asStateFlow()

    val progress: StateFlow<PlayerProgress> =
        controller.state.sinceConnected().map { it.toPlayerProgress() }.shownAs(PlayerProgress())

    /** The light of the current song's cover; null while there is none. */
    val light: StateFlow<CoverLight?> =
        ui.map { it.song?.coverUrl }.dropWhile { it == null }.coverLights(covers).shownAs(null)

    val messages: Flow<PlayerMessage> = merge(controller.state.problemMessages(), told.receiveAsFlow())

    /** Where the sound plays; null where Android offers no picker, so the player shows no button. */
    val outputDevice: StateFlow<OutputDevice?> = output.device

    /** The phone's media volume, watched only while the player is on screen; null where it can't be changed. */
    val mediaVolume: StateFlow<Float?> = volume.level.shownAs(null)

    fun setVolume(fraction: Float) = volume.set(fraction)

    fun togglePlay() = command { controller.playPause() }

    fun next() = command { controller.skipToNext() }

    /** The song before, or this one from its start once it has played for 3 seconds. */
    fun previous() = command { controller.skipToPrevious() }

    fun seekTo(position: Duration) = command { controller.seekTo(position) }

    fun toggleShuffle() = command { controller.setShuffle(!ui.value.shuffle) }

    /** Off, then the queue, then this song. */
    fun cycleRepeat() = command { controller.cycleRepeat() }

    /** Stops the music and empties the queue; the screen has asked first. */
    fun clearQueue() = command { controller.clearQueue() }

    /** Android's own output picker; if it won't open, the user is told where else to look. */
    fun openOutputPicker() {
        if (!output.openPicker()) told.trySend(PlayerMessage.NoOutputPicker)
        output.refresh()
    }

    /** Plays this song of the queue now. */
    fun playFromQueue(song: QueueSong) = edit(QueueEdit.PLAY, song) { controller.skipToQueueItem(song.id) }

    /** Moves the song to right after the playing one. */
    fun playNextFromQueue(song: QueueSong) {
        val now = queue.value.current ?: return
        if (song.id == now.id) return
        val order = queueOrder() - song.id
        moveInQueue(QueueMove(song.id, now.id, order.toMutableList().apply { add(indexOf(now.id) + 1, song.id) }), song)
    }

    /** Moves a song as [move] says; the screen shows the new order at once, and playback's answer settles it. */
    fun moveInQueue(move: QueueMove, song: QueueSong) {
        moving.value = move.order
        edit(QueueEdit.MOVE, song, after = { if (moving.value === move.order) moving.value = null }) {
            controller.move(move.song, move.after)
        }
    }

    /**
     * Takes the song out of the queue on screen at once. Playback loses it when [commitRemoval]
     * runs: once its message has gone, when the queue closes, or as it comes to play. Taking out a
     * second song first completes the first one's removal.
     */
    fun removeFromQueue(song: QueueSong) {
        commitRemoval()
        removing.value = song
    }

    /** Puts the song back, if its removal hasn't been completed. */
    fun undoRemoval(song: QueueSong) {
        removing.compareAndSet(song, null)
    }

    /** Removes for real the song taken out on screen, if there is one. */
    fun commitRemoval() {
        val song = removing.getAndUpdate { null } ?: return
        edit(QueueEdit.REMOVE, song) { controller.remove(song.id) }
    }

    /** Reads the output device again, when the app comes back or a picker has closed. */
    fun refreshOutput() = output.refresh()

    private fun command(action: suspend () -> Unit) {
        viewModelScope.launch { action() }
    }

    /** A song taken out can't be allowed to play: if it becomes the playing one, it goes at once. */
    private fun removeBeforeItPlays(state: PlaybackState) {
        if (state.currentEntry?.songId == removing.value?.id) commitRemoval()
    }

    private fun queueOrder(): List<SongId> {
        val shown = queue.value
        return shown.earlier.map { it.id } + listOfNotNull(shown.current?.id) + shown.upcoming.map { it.id } +
            listOfNotNull(removing.value?.id)
    }

    /** Sends an edit; if playback refuses it, the screen falls back to playback's queue and says so. */
    private fun edit(kind: QueueEdit, song: QueueSong, after: () -> Unit = {}, action: suspend () -> AppResult<Unit>) {
        viewModelScope.launch {
            editing.update { it + 1 }
            try {
                val result = action()
                // A song already gone needs no word about removing it.
                val gone = kind == QueueEdit.REMOVE && result is AppResult.Failure && result.error == AppError.NotFound
                if (result is AppResult.Failure && !gone) told.trySend(PlayerMessage.QueueEditFailed(kind, song.title))
            } finally {
                editing.update { it - 1 }
                after()
            }
        }
    }

    private fun <T> Flow<T>.shownAs(first: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), first)

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}

/**
 * What the service really said. Until it answers, the controller reports an empty queue, which
 * would make the song vanish for a moment each time the app is opened again; that is left out. If
 * the service goes away, the last song stays, stopped: pressing play brings the service back.
 */
/**
 * Playback's queue, and while playback is out of reach the last queue it reported, marked with the
 * connection as it really is, so the queue sheet can say that its edits wait.
 */
private fun Flow<PlaybackState>.withLastQueue(): Flow<PlaybackState> = flow {
    var last: PlaybackState? = null
    collect { state ->
        if (state.connection == ConnectionStatus.CONNECTED) {
            last = state
            emit(state)
        } else {
            emit(last?.copy(connection = state.connection) ?: state)
        }
    }
}

private fun Flow<PlaybackState>.sinceConnected(): Flow<PlaybackState> = flow {
    var last: PlaybackState? = null
    collect { state ->
        if (state.connection == ConnectionStatus.CONNECTED) {
            last = state
            emit(state)
        } else {
            last?.let { emit(it.copy(status = PlayerStatus.IDLE, isPlaying = false, playWhenReady = false, problem = null)) }
            last = null
        }
    }
}

/** Whether the queue sheet shows the same for both. The position isn't in it, and changes twice a second. */
private fun sameQueue(one: PlaybackState, other: PlaybackState): Boolean =
    one.queue == other.queue &&
        one.currentIndex == other.currentIndex &&
        one.connection == other.connection &&
        one.shuffleEnabled == other.shuffleEnabled &&
        one.repeatMode == other.repeatMode
