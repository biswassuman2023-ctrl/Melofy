package com.opentune.app.ui.feature.nowplaying

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.playback.sound.SleepAt
import com.opentune.app.playback.sound.SleepTimer
import com.opentune.app.ui.components.Choice
import com.opentune.app.ui.components.ChoiceDialog
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay

/** When the music should stop by itself; with a timer set, also turning it off. */
@Composable
internal fun SleepTimerDialog(timer: SleepTimer, onDismiss: () -> Unit) {
    val set by timer.state.collectAsStateWithLifecycle()
    val left = timer.minutesLeft()
    val title = stringResource(R.string.sleep_timer)
    ChoiceDialog(
        title = if (left == null) title else pluralStringResource(R.plurals.sleep_timer_left, left, left),
        choices = TIMES.map { minutes ->
            Choice(pluralStringResource(R.plurals.sleep_minutes, minutes, minutes)) { timer.start(minutes.minutes) }
        } + Choice(stringResource(R.string.sleep_end_of_song), chosen = set == SleepAt.EndOfSong) { timer.startAtEndOfSong() },
        onDismiss = onDismiss,
        extra = if (set != null) Choice(stringResource(R.string.sleep_turn_off)) { timer.cancel() } else null,
    )
}

/** The menu's words for the timer, with what is left of it. */
@Composable
internal fun sleepTimerLabel(timer: SleepTimer): String {
    val set by timer.state.collectAsStateWithLifecycle()
    val left = timer.minutesLeft()
    return when {
        set == SleepAt.EndOfSong -> stringResource(R.string.sleep_timer_end_of_song)
        left != null -> pluralStringResource(R.plurals.sleep_timer_left, left, left)
        else -> stringResource(R.string.sleep_timer)
    }
}

/** Whole minutes left, rounded up, kept current while shown. */
@Composable
private fun SleepTimer.minutesLeft(): Int? {
    val set by state.collectAsStateWithLifecycle()
    val left by produceState(remaining(), set) {
        value = remaining()
        while (value != null) {
            delay(REFRESH_MILLIS)
            value = remaining()
        }
    }
    return left?.takeIf { set is SleepAt.Time }?.roundedUpMinutes()
}

private fun Duration.roundedUpMinutes(): Int = ((inWholeMilliseconds + MINUTE_MILLIS - 1) / MINUTE_MILLIS).toInt().coerceAtLeast(1)

private val TIMES = listOf(15, 30, 45, 60)
private const val REFRESH_MILLIS = 5_000L
private const val MINUTE_MILLIS = 60_000L
