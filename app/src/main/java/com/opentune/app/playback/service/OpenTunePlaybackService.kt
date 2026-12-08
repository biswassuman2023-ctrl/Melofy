package com.opentune.app.playback.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Process
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.opentune.app.MainActivity
import com.opentune.app.core.common.dispatcher.DefaultDispatcher
import com.opentune.app.R
import com.opentune.app.playback.di.ForegroundServiceTimeout
import com.opentune.app.playback.player.PlayerFactory
import com.opentune.app.playback.session.ControllerAccessPolicy
import com.opentune.app.playback.session.OpenTuneSessionCallback
import com.opentune.app.provider.resolver.PlaybackResolver
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Owns Melofy's single player and media session. Media3 moves the service into the foreground
 * (type `mediaPlayback`) while playing, shows the media notification, and leaves the foreground
 * after [ForegroundServiceTimeout] of pause, stop or error. Swiping Melofy away from recents keeps
 * playing only if something is playing (Media3's default `onTaskRemoved`).
 */
@AndroidEntryPoint
@OptIn(UnstableApi::class)
class OpenTunePlaybackService : MediaSessionService() {

    @Inject lateinit var playerFactory: PlayerFactory

    @Inject lateinit var events: PlaybackServiceEvents

    @Inject lateinit var resolver: PlaybackResolver

    @Inject
    @DefaultDispatcher
    lateinit var warmUpDispatcher: CoroutineDispatcher

    /** Lives as long as the service; only used for the warm-up. */
    private var serviceScope: CoroutineScope? = null

    @JvmField
    @Inject
    @field:ForegroundServiceTimeout
    var foregroundServiceTimeoutMs: Long = 0L

    private var mediaSession: MediaSession? = null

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
        mediaSession = MediaSession.Builder(this, playerFactory.create())
            .setCallback(OpenTuneSessionCallback(ControllerAccessPolicy(Process.myUid(), packageName)))
            .setSessionActivity(openAppIntent())
            .build()
        warmUpProviders()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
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
     * Lets playback providers do their one-time setup now (YouTube: 4–6 s in the 3D.7 measurement,
     * after which a first song started in about 1–2 s instead of 3–4 s), so the first song starts sooner. Failures are ignored: the first resolve
     * then does the setup itself. Cancelled when the service is destroyed.
     */
    private fun warmUpProviders() {
        val scope = CoroutineScope(SupervisorJob() + warmUpDispatcher).also { serviceScope = it }
        scope.launch {
            val warmed = resolver.warmUp()
            Log.d(TAG, "Warmed up playback providers: ${warmed.joinToString { it.value }}")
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
