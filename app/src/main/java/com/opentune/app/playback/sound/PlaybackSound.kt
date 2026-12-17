package com.opentune.app.playback.sound

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the app shows about the sound, filled in by the playback service in the same process (a
 * Media3 controller isn't told all of it): the playing song's real format, and the sleep timer.
 */
@Singleton
class PlaybackSound @Inject constructor(val sleepTimer: SleepTimer) {
    private val current = MutableStateFlow<PlayingFormat?>(null)

    /** Null until the playing song's file has been opened. It names the song it belongs to. */
    val format: StateFlow<PlayingFormat?> = current.asStateFlow()

    internal fun report(format: PlayingFormat?) {
        current.value = format
    }
}
