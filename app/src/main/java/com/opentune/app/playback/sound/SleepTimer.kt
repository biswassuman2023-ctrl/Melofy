package com.opentune.app.playback.sound

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** When the music should stop by itself. */
sealed interface SleepAt {
    /** At this time of the phone's running clock ([SleepTimer.remaining]). */
    data class Time(val end: Duration) : SleepAt

    /** When the song then playing ends. */
    data object EndOfSong : SleepAt
}

/**
 * The sleep timer the user has set, if any. It only remembers it: the playback service does the
 * stopping ([SleepStopper]), so it works with the screen off and the app closed. It isn't saved,
 * and goes when the service goes, because then nothing plays.
 */
@Singleton
class SleepTimer(private val now: () -> Duration) {

    @Inject
    constructor() : this({ SystemClock.elapsedRealtime().milliseconds })

    private val set = MutableStateFlow<SleepAt?>(null)
    val state: StateFlow<SleepAt?> = set.asStateFlow()

    /** Stops the music after [time], in place of any timer before. */
    fun start(time: Duration) {
        require(time.isPositive()) { "A sleep timer needs some time" }
        set.value = SleepAt.Time(now() + time)
    }

    fun startAtEndOfSong() {
        set.value = SleepAt.EndOfSong
    }

    fun cancel() {
        set.value = null
    }

    /** How long is left, never below zero; null without a timer, or when it waits for the song's end. */
    fun remaining(): Duration? = (set.value as? SleepAt.Time)?.let { (it.end - now()).coerceAtLeast(Duration.ZERO) }
}
