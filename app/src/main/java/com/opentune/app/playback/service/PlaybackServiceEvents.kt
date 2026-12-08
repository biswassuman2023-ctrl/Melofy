package com.opentune.app.playback.service

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Things the playback service reports that a caller may need to explain later. For now: how often
 * Android refused to start the foreground service (`ForegroundServiceStartNotAllowedException`,
 * Android 12+), which usually means playback was asked to start while Melofy was in the background.
 */
@Singleton
class PlaybackServiceEvents @Inject constructor() {
    private val failures = MutableStateFlow(0)

    /** Number of refused foreground starts since the process started. */
    val foregroundStartFailures: StateFlow<Int> = failures.asStateFlow()

    fun recordForegroundStartFailure() = failures.update { it + 1 }
}
