package com.opentune.app.playback.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Process
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.DefaultDispatcher
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.common.dispatcher.MainDispatcher
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.repository.HistorySettingRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.PlaybackQueueRepository
import com.opentune.app.playback.di.ForegroundServiceTimeout
import com.opentune.app.playback.history.PlayHistoryRecorder
import com.opentune.app.playback.player.FailedItemRecovery
import com.opentune.app.playback.player.PlayerFactory
import com.opentune.app.playback.player.ShuffleOrderKeeper
import com.opentune.app.playback.session.ControllerAccessPolicy
import com.opentune.app.playback.session.OpenTuneSessionCallback
import com.opentune.app.playback.state.QueuePersistence
import com.opentune.app.provider.resolver.PlaybackResolver
import dagger.hilt.android.AndroidEntryPoint
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Owns Melofy's single player and media session; the player's playlist is the queue. Its
 * [FailedItemRecovery] skips failed songs and [ShuffleOrderKeeper] keeps the current song first
 * when shuffling, with or without a UI connected (CLAUDE.md §3.3). On creation it restores the saved queue
 * paused and unprepared, and from then on saves it (`QueuePersistence`, CLAUDE.md §3.4). Media3 moves the service into the foreground
 * (type `mediaPlayback`) while playing, shows the media notification, and leaves the foreground
 * after [ForegroundServiceTimeout] of pause, stop or error. Swiping Melofy away from recents keeps
 * playing only if something is playing (Media3's default `onTaskRemoved`). Providers are warmed up
 * on the user's first Play, never at start-up ([FirstPlayWarmUp]).
 */
@AndroidEntryPoint
@OptIn(UnstableApi::class)
class OpenTunePlaybackService : MediaSessionService() {

    @Inject lateinit var playerFactory: PlayerFactory

    @Inject lateinit var events: PlaybackServiceEvents

    @Inject lateinit var resolver: PlaybackResolver

    @Inject lateinit var queueRepository: PlaybackQueueRepository

    @Inject lateinit var playHistory: PlayHistoryRepository

    @Inject lateinit var historySetting: HistorySettingRepository

    @Inject lateinit var clock: Clock

    @Inject
    @MainDispatcher
    lateinit var mainDispatcher: CoroutineDispatcher

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    /** Outlives the service, for the final queue save (3G). */
    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    @DefaultDispatcher
    lateinit var warmUpDispatcher: CoroutineDispatcher

    /** Lives as long as the service; only used for the warm-up on the first Play. */
    private var serviceScope: CoroutineScope? = null

    @JvmField
    @Inject
    @field:ForegroundServiceTimeout
    var foregroundServiceTimeoutMs: Long = 0L

    private var mediaSession: MediaSession? = null

    /** Saves the queue one last time and drops the player listeners' pending work (before the player is released). */
    private var releasePlayerHelpers: (() -> Unit)? = null

    override fun onCreate() {
        super.onCreate() // Hilt injects here.
        setForegroundServiceTimeoutMs(foregroundServiceTimeoutMs)
        setListener(ForegroundStartListener())
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.playback_notification_channel_name)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notification) },
        )
        val player = playerFactory.create()
        val recovery = FailedItemRecovery(player, events).also(player::addListener)
        val shuffle = ShuffleOrderKeeper(player).also(player::addListener)
        val warmUp = firstPlayWarmUp().also(player::addListener)
        val history = playHistoryRecorder(player).also(player::addListener)
        val queue = QueuePersistence(
            player = player,
            repository = queueRepository,
            restoreShuffleOrder = shuffle::restore,
            main = mainDispatcher,
            io = ioDispatcher,
            finalScope = applicationScope,
            clock = clock,
        )
        releasePlayerHelpers = {
            queue.release()
            recovery.release()
            shuffle.release()
            history.release()
            player.removeListener(warmUp)
        }
        mediaSession = MediaSession.Builder(this, player)
            .setCallback(OpenTuneSessionCallback(ControllerAccessPolicy(Process.myUid(), packageName), queue))
            .setSessionActivity(openAppIntent())
            .build()
        queue.start() // 3G: restores the saved queue paused, then starts saving
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        releasePlayerHelpers?.invoke()
        releasePlayerHelpers = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        serviceScope?.cancel()
        serviceScope = null
        clearListener()
        super.onDestroy()
    }

    /**
     * Lets playback providers do their one-time setup (YouTube: 4–6 s in the 3D.7 measurement) on
     * the user's first Play, in the background, so starting the service, restoring the queue or
     * connecting a controller contacts no provider. Failures are ignored: the first resolve then
     * does the setup itself, and a later Play tries again. Cancelled when the service is destroyed.
     */
    private fun firstPlayWarmUp(): FirstPlayWarmUp {
        val scope = CoroutineScope(SupervisorJob() + warmUpDispatcher).also { serviceScope = it }
        return FirstPlayWarmUp(
            scope = scope,
            onResult = { warmed -> Log.d(TAG, "Warmed up playback providers: ${warmed.joinToString { it.value }}") },
            warmUp = resolver::warmUp,
        )
    }

    /**
     * Counts what is really heard (Phase 5), with or without a screen. It writes in the application's
     * scope, so a play counted just before the service goes is still saved.
     */
    private fun playHistoryRecorder(player: Player) = PlayHistoryRecorder(player) { song ->
        applicationScope.launch(ioDispatcher) {
            val result = appResultOf { if (historySetting.rememberPlays.first()) playHistory.record(song) else null }
            val failure = result as? AppResult.Failure ?: (result as AppResult.Success).value as? AppResult.Failure
            if (failure != null) Log.w(TAG, "Remembering a play failed (${failure.error::class.simpleName})")
        }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private inner class ForegroundStartListener : Listener {
        override fun onForegroundServiceStartNotAllowedException() {
            Log.w(TAG, "Android refused to start the playback foreground service")
            events.recordForegroundStartFailure()
        }
    }

    private companion object {
        const val TAG = "OpenTunePlayback"
    }
}
