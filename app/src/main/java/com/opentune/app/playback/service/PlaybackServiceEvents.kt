package com.opentune.app.playback.service

import com.opentune.app.playback.player.PlaybackProblem
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Things the playback service reports that a caller may need to explain later. Process-wide, so
 * the UI-side controller reads what the service-side player saw (a player error's own cause is
 * lost on its way to a controller):
 *
 * - how often Android refused to start the foreground service (`ForegroundServiceStartNotAllowedException`,
 *   Android 12+), which usually means playback was asked to start while Melofy was in the background;
 * - the last playback problem ([lastProblem]).
 */
@Singleton
class PlaybackServiceEvents @Inject constructor() {
    private val failures = MutableStateFlow(0)
    private val problem = MutableStateFlow<PlaybackProblem?>(null)
    private val occurrences = AtomicLong()

    /** Number of refused foreground starts since the process started. */
    val foregroundStartFailures: StateFlow<Int> = failures.asStateFlow()

    /**
     * The last problem a song had, with a growing [PlaybackProblem.occurrence]. A problem that
     * stopped playback is cleared once a song plays again; a skipped song's problem stays until
     * the next one.
     */
    val lastProblem: StateFlow<PlaybackProblem?> = problem.asStateFlow()

    fun recordForegroundStartFailure() = failures.update { it + 1 }

    fun reportProblem(reported: PlaybackProblem) {
        problem.value = reported.copy(occurrence = occurrences.incrementAndGet())
    }

    fun onSongReady() = problem.update { if (it?.stoppedPlayback == true) null else it }
}
