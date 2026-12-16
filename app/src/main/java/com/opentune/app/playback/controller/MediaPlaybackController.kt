package com.opentune.app.playback.controller

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.MainDispatcher
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.player.start
import com.opentune.app.playback.player.toMediaItem
import com.opentune.app.playback.service.PlaybackServiceEvents
import com.opentune.app.playback.session.AddPlace
import com.opentune.app.playback.session.QueueEdit
import com.opentune.app.playback.session.QueueEditCommands
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [PlaybackController] over a Media3 [MediaController] to the playback service (CLAUDE.md §3.3).
 * Keeps no queue of its own: [state] is rebuilt from the controller's player after every Media3
 * event (and every [POSITION_INTERVAL] while playing), plus the service's last problem.
 *
 * Connected while [state] has collectors or a command runs; released [RELEASE_DELAY] after both
 * stop. Every Media3 call runs on the main thread.
 */
@Singleton
class MediaPlaybackController @Inject constructor(
    @ApplicationContext context: Context,
    private val events: PlaybackServiceEvents,
    @param:MainDispatcher private val main: CoroutineDispatcher,
    @param:ApplicationScope appScope: CoroutineScope,
) : PlaybackController {

    private val scope = CoroutineScope(appScope.coroutineContext + main)
    private val mutableState = MutableStateFlow(PlaybackState())
    private val commandsRunning = MutableStateFlow(0)
    private val queueCommands = Mutex()
    private val reader = PlaybackStateReader()
    private var poller: Job? = null
    private var jumps = 0
    private val connection = ControllerConnection(context, scope, PlayerEvents(), ::publish)

    override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()

    init {
        scope.launch {
            combine(mutableState.subscriptionCount, commandsRunning) { collectors, commands -> collectors + commands > 0 }
                .distinctUntilChanged()
                .collectLatest { inUse ->
                    if (inUse) {
                        if (mutableState.subscriptionCount.value > 0) connection.connect()
                    } else {
                        delay(RELEASE_DELAY)
                        connection.release()
                    }
                }
        }
        scope.launch { events.lastProblem.collect { publish() } }
    }

    override fun moment(): PlaybackMoment {
        val player = connection.controller?.takeIf { connection.status == ConnectionStatus.CONNECTED }
            ?: return PlaybackMoment(jumps = jumps)
        return PlaybackMoment(
            songId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }?.let(::SongId),
            position = player.currentPosition.coerceAtLeast(0).milliseconds,
            advancing = player.isPlaying,
            jumps = jumps,
        )
    }

    override suspend fun play(songs: List<Song>, startIndex: Int) = queueCommand { player ->
        when (val plan = QueueCommands.play(songs.map { it.id }, startIndex)) {
            is AppResult.Failure -> plan
            is AppResult.Success -> ok.also { player.replaceQueue(plan.value, songs) }
        }
    }

    override suspend fun playNow(song: Song) = add(AddPlace.PLAY_NOW, listOf(song))

    override suspend fun playNext(songs: List<Song>) = add(AddPlace.PLAY_NEXT, songs)

    override suspend fun addToQueue(songs: List<Song>) = add(AddPlace.END, songs)

    override suspend fun skipToQueueItem(songId: SongId) = queueCommand { edit(it, QueueEdit.SkipTo(songId)) }

    override suspend fun remove(songId: SongId) = queueCommand { edit(it, QueueEdit.Remove(songId)) }

    override suspend fun move(songId: SongId, after: SongId?) = queueCommand { edit(it, QueueEdit.Move(songId, after)) }

    override suspend fun clearQueue() = queueCommand { player ->
        player.pause()
        player.clearMediaItems()
        player.stop()
        ok
    }

    override suspend fun playPause() = command { player ->
        val active = player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING
        when {
            player.playWhenReady && active -> ok.also { player.pause() }
            player.mediaItemCount == 0 -> AppResult.Failure(AppError.Unexpected("The queue is empty"))
            else -> ok.also { player.start() }
        }
    }

    override suspend fun seekTo(position: Duration) = command { player ->
        if (player.mediaItemCount == 0) {
            AppResult.Failure(AppError.Unexpected("The queue is empty"))
        } else {
            ok.also { player.seekTo(position.inWholeMilliseconds.coerceAtLeast(0)) }
        }
    }

    override suspend fun skipToNext() = command { player -> ok.also { player.seekToNext(); player.prepareIfIdle() } }

    override suspend fun skipToPrevious() = command { player -> ok.also { player.seekToPrevious(); player.prepareIfIdle() } }

    override suspend fun setShuffle(enabled: Boolean) = command { player -> ok.also { player.shuffleModeEnabled = enabled } }

    override suspend fun cycleRepeat() = command { player ->
        val current = reader.read(player, ConnectionStatus.CONNECTED, null).repeatMode
        ok.also { player.repeatMode = current.next().toMedia3() }
    }

    /** Releases the controller at once instead of after [RELEASE_DELAY]; for tests that stop the service. */
    @VisibleForTesting
    internal suspend fun disconnectNow() = withContext(main) { connection.release() }

    /**
     * A command that changes the queue. They run one at a time, in the order they were called.
     * Transport commands ([command]) don't wait for them.
     */
    private suspend fun queueCommand(block: suspend (MediaController) -> AppResult<Unit>): AppResult<Unit> =
        withContext(main) { queueCommands.withLock { command(block) } }

    /** Runs [block] on the main thread with a connected controller; never throws (except cancellation). */
    private suspend fun command(block: suspend (MediaController) -> AppResult<Unit>): AppResult<Unit> = withContext(main) {
        commandsRunning.update { it + 1 }
        try {
            val player = connection.connect() ?: return@withContext AppResult.Failure(AppError.Unexpected("Playback service unavailable"))
            when (val outcome = appResultOf { block(player) }) {
                is AppResult.Success -> outcome.value
                is AppResult.Failure -> outcome
            }.also { publish() }
        } finally {
            commandsRunning.update { it - 1 }
        }
    }

    private suspend fun add(place: AddPlace, songs: List<Song>): AppResult<Unit> = queueCommand { player ->
        if (songs.isEmpty()) ok else edit(player, QueueEdit.Add(place, songs.map { it.toMediaItem() }))
    }

    /** Has the service apply [edit] to its own queue; when it answers, this controller shows the result. */
    private suspend fun edit(player: MediaController, edit: QueueEdit): AppResult<Unit> {
        val sent = player.sendCustomCommand(QueueEditCommands.commandFor(edit), QueueEditCommands.argsFor(edit))
        val result = withTimeoutOrNull(EDIT_TIMEOUT) { sent.await() }
        return when (result?.resultCode) {
            SessionResult.RESULT_SUCCESS -> ok
            SessionError.ERROR_BAD_VALUE -> AppResult.Failure(AppError.NotFound)
            else -> AppResult.Failure(AppError.Unexpected("Queue edit failed (${result?.resultCode})"))
        }
    }

    private fun Player.replaceQueue(plan: QueuePlan, songs: List<Song>) {
        val byId = songs.distinctBy { it.id }.associateBy { it.id }
        for (op in plan.ops) {
            if (op is QueueOp.Replace) setMediaItems(op.songs.map { byId.getValue(it).toMediaItem() }, op.startIndex, 0)
        }
        start()
    }

    private fun Player.prepareIfIdle() {
        if (playbackState == Player.STATE_IDLE && mediaItemCount > 0) prepare()
    }

    /** Rebuilds [state] from the controller. Main thread. */
    private fun publish() {
        val player = connection.controller
        val problem = events.lastProblem.value
        mutableState.value = if (player != null && connection.status == ConnectionStatus.CONNECTED) {
            reader.read(player, ConnectionStatus.CONNECTED, problem)
        } else {
            PlaybackState(connection = connection.status, problem = problem)
        }
        updatePoller(mutableState.value.isPlaying)
    }

    private fun updatePoller(playing: Boolean) {
        if (playing && poller?.isActive != true) {
            poller = scope.launch {
                while (isActive) {
                    delay(POSITION_INTERVAL)
                    publish()
                }
            }
        } else if (!playing) {
            poller?.cancel()
            poller = null
        }
    }

    private inner class PlayerEvents : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish()

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            jumps++
        }
    }

    companion object {
        val POSITION_INTERVAL: Duration = 500.milliseconds
        val RELEASE_DELAY: Duration = 5.seconds
        /** Only a safeguard: a reply that never comes must not block every later queue command. */
        private val EDIT_TIMEOUT: Duration = 10.seconds
        private val ok: AppResult<Unit> = AppResult.Success(Unit)
    }
}
