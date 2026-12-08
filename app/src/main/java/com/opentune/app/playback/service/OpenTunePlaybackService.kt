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
import com.opentune.app.R
import com.opentune.app.playback.di.ForegroundServiceTimeout
import com.opentune.app.playback.player.PlayerFactory
import com.opentune.app.playback.session.ControllerAccessPolicy
import com.opentune.app.playback.session.OpenTuneSessionCallback
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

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
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        clearListener()
        super.onDestroy()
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
