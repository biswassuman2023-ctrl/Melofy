package com.opentune.app.playback.controller

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.MainDispatcher
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.player.toMediaItem
import com.opentune.app.playback.service.PlaybackServiceEvents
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
import kotlinx.coroutines.withContext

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
    private var poller: Job? = null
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

    override suspend fun play(songs: List<Song>, startIndex: Int) = command { apply(it, QueueCommands.play(songs, startIndex)) }

    override suspend fun playNow(song: Song) = command { apply(it, QueueCommands.playNow(it.songIds(), it.currentIndexOrNull(), song)) }

    override suspend fun playNext(songs: List<Song>) =
        command { apply(it, QueueCommands.playNext(it.songIds(), it.currentIndexOrNull(), songs)) }

    override suspend fun addToQueue(songs: List<Song>) =
        command { apply(it, QueueCommands.addToQueue(it.songIds(), it.currentIndexOrNull(), songs)) }

    override suspend fun skipToQueueItem(index: Int) = command { player ->
        QueueCommands.checkIndex(index, player.mediaItemCount) ?: run {
            player.seekToDefaultPosition(index)
            player.start()
            ok
        }
    }

    override suspend fun remove(index: Int) = command { player ->
        QueueCommands.checkIndex(index, player.mediaItemCount) ?: ok.also { player.removeMediaItem(index) }
    }

    override suspend fun move(from: Int, to: Int) = command { player ->
        QueueCommands.checkIndex(from, player.mediaItemCount)
            ?: QueueCommands.checkIndex(to, player.mediaItemCount)
            ?: ok.also { player.moveMediaItem(from, to) }
    }

    override suspend fun clearQueue() = command { player ->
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
        val current = player.snapshot().toPlaybackState(ConnectionStatus.CONNECTED, null).repeatMode
        ok.also { player.repeatMode = current.next().toMedia3() }
    }

    /** Releases the controller at once instead of after [RELEASE_DELAY]; for tests that stop the service. */
    @VisibleForTesting
    internal suspend fun disconnectNow() = withContext(main) { connection.release() }

    /** Runs [block] on the main thread with a connected controller; never throws (except cancellation). */
    private suspend fun command(block: (MediaController) -> AppResult<Unit>): AppResult<Unit> = withContext(main) {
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

    private fun apply(player: MediaController, plan: AppResult<QueuePlan>): AppResult<Unit> {
        val steps = when (plan) {
            is AppResult.Failure -> return plan
            is AppResult.Success -> plan.value
        }
        val wasEmpty = player.mediaItemCount == 0
        for (op in steps.ops) {
            when (op) {
                is QueueOp.Replace -> player.setMediaItems(op.songs.map { it.toMediaItem() }, op.startIndex, 0)
                is QueueOp.Insert -> insert(player, op)
                is QueueOp.Move -> player.moveMediaItem(op.from, op.to)
                is QueueOp.SeekTo -> player.seekToDefaultPosition(op.index)
            }
        }
        when {
            steps.startPlayback -> player.start()
            wasEmpty && player.mediaItemCount > 0 -> {
                player.pause() // D-3F-6: prepared, not playing
                player.prepare()
            }
        }
        return ok
    }

    /**
     * An insert at the end is sent as an append, so it still lands at the end if the session holds
     * more songs than this controller saw (3G: a queue restored while this command was on its way).
     */
    private fun insert(player: MediaController, op: QueueOp.Insert) {
        val items = op.songs.map { it.toMediaItem() }
        if (op.index >= player.mediaItemCount) player.addMediaItems(items) else player.addMediaItems(op.index, items)
    }

    /** Plays the current item: prepares it again after an error (a retry) and restarts it after the end. */
    private fun Player.start() {
        if (playbackState == Player.STATE_IDLE) prepare()
        if (playbackState == Player.STATE_ENDED) seekToDefaultPosition()
        play()
    }

    private fun Player.prepareIfIdle() {
        if (playbackState == Player.STATE_IDLE && mediaItemCount > 0) prepare()
    }

    private fun Player.songIds(): List<SongId> = (0 until mediaItemCount).map { SongId(getMediaItemAt(it).mediaId) }

    private fun Player.currentIndexOrNull(): Int? = currentMediaItemIndex.takeIf { mediaItemCount > 0 }

    /** Rebuilds [state] from the controller. Main thread. */
    private fun publish() {
        val player = connection.controller
        val problem = events.lastProblem.value
        mutableState.value = if (player != null && connection.status == ConnectionStatus.CONNECTED) {
            player.snapshot().toPlaybackState(ConnectionStatus.CONNECTED, problem)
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
    }

    companion object {
        val POSITION_INTERVAL: Duration = 500.milliseconds
        val RELEASE_DELAY: Duration = 5.seconds
        private val ok: AppResult<Unit> = AppResult.Success(Unit)
    }
}
