package com.opentune.app.playback.sound

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.opentune.app.core.common.dispatcher.MainDispatcher
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import com.opentune.app.playback.source.AutomaticQuality
import com.opentune.app.playback.source.StreamSizes
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Everything about sound the playback service does besides playing: skipping silence, the sleep
 * timer, the automatic quality's eye on stalls, the phone's equaliser, and telling the app the
 * playing file's real format. It works on the one player and never builds another.
 */
@OptIn(UnstableApi::class)
class ServiceSound @Inject constructor(
    private val settings: PlaybackSettingsRepository,
    private val automatic: AutomaticQuality,
    private val sizes: StreamSizes,
    private val sound: PlaybackSound,
    private val equalizer: DeviceEqualizer,
    @param:MainDispatcher private val main: CoroutineDispatcher,
) {
    /**
     * The saved settings, for building the player: Media3 fixes the output format then. The service
     * has to have its player before it returns from `onCreate`, so this waits for one small file,
     * and no longer than [READ_LIMIT]; then the defaults do.
     */
    fun savedSettings(): PlaybackSettings =
        runBlocking { withTimeoutOrNull(READ_LIMIT) { settings.settings.first() } } ?: PlaybackSettings()

    /** Looks after [player] until the returned function is called, which must be before it is released. */
    fun attach(player: ExoPlayer): () -> Unit {
        val scope = CoroutineScope(SupervisorJob() + main)
        scope.launch { settings.settings.collect { player.skipSilenceEnabled = it.skipSilence } }
        val sleep = SleepStopper(player, sound.sleepTimer, scope)
        val session = EqualizerSession(player, equalizer)
        val listeners = listOf(sleep, session, StallWatcher(automatic::onStall), FormatReporter())
        listeners.forEach(player::addListener)
        return {
            listeners.forEach(player::removeListener)
            sleep.release()
            session.release()
            scope.cancel()
            sound.report(null)
        }
    }

    private inner class FormatReporter : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(*FORMAT_EVENTS)) sound.report(player.readPlayingFormat(sizes))
        }
    }

    private companion object {
        val READ_LIMIT = 500.milliseconds
        val FORMAT_EVENTS = intArrayOf(
            Player.EVENT_TRACKS_CHANGED,
            Player.EVENT_MEDIA_ITEM_TRANSITION,
            Player.EVENT_TIMELINE_CHANGED,
            Player.EVENT_PLAYBACK_STATE_CHANGED,
        )
    }
}

/** Keeps the phone's equaliser told of the player's sound, from the first time it is heard. */
@OptIn(UnstableApi::class)
private class EqualizerSession(private val player: ExoPlayer, private val equalizer: DeviceEqualizer) : Player.Listener {
    private var open: Int? = null

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) follow(player.audioSessionId)
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        if (open != null) follow(audioSessionId)
    }

    private fun follow(session: Int) {
        if (session == open || session == C.AUDIO_SESSION_ID_UNSET) return
        release()
        equalizer.open(session)
        open = session
    }

    fun release() {
        open?.let(equalizer::close)
        open = null
    }
}
