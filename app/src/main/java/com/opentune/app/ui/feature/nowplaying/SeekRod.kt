package com.opentune.app.ui.feature.nowplaying

import android.content.res.Resources
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.SongId
import com.opentune.app.ui.components.songLength
import com.opentune.app.ui.feature.player.PlayerProgress
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The seek bar, with the times below it. Drag or tap it; the sound moves when the finger lifts, and
 * the rod keeps the finger's place until playback catches up, 2 s at most. A song of unknown length
 * can't be sought: its rod stands still and its end time is left out. [wavy] draws the track as a
 * curve with a dot; [live] is a finer reading of [progress] for drawing it.
 */
@Composable
fun SeekRod(
    songId: SongId,
    progress: () -> PlayerProgress,
    onSeek: (Duration) -> Unit,
    modifier: Modifier = Modifier,
    wavy: Boolean = false,
    live: (() -> Float)? = null,
) {
    val seek = rememberUpdatedState(onSeek)
    val current = rememberUpdatedState(progress)
    // A new song cancels a drag and a hold.
    var dragged by remember(songId) { mutableStateOf<Float?>(null) }
    var held by remember(songId) { mutableStateOf<Float?>(null) }
    val shown: () -> Float = { dragged ?: held ?: current.value().fraction }
    val drawn: () -> Float = { dragged ?: held ?: live?.invoke() ?: current.value().fraction }
    // Read through derivedStateOf so the rod recomposes when the length changes, not twice a second.
    val length by remember { derivedStateOf { current.value().duration?.takeIf { it.isPositive() } } }
    // Where the song is: the rod's place along a known length, else what playback reports.
    val at: () -> Duration = { length?.let { it * shown().toDouble() } ?: current.value().position }

    LaunchedEffect(held) {
        val target = held ?: return@LaunchedEffect
        val total = length ?: return@LaunchedEffect
        withTimeoutOrNull(HOLD_MILLIS) { snapshotFlow { current.value().fraction }.first { caughtUp(it, target, total) } }
        held = null
    }
    fun seekTo(fraction: Float) {
        val total = length ?: return
        val target = fraction.coerceIn(0f, 1f)
        held = target
        // Whole milliseconds: what playback can seek to.
        seek.value((total * target.toDouble()).inWholeMilliseconds.milliseconds)
    }

    Column(modifier) {
        RodTrack(shown, at, length, ::seekTo, onDrag = { dragged = it }) {
            if (wavy) WavyTrackLine(drawn, dragged != null, seekable = length != null) else StraightTrackLine(drawn, dragged != null)
        }
        Times(at, length, Modifier.padding(horizontal = PlayerGutter).offset(y = TimesLift))
    }
}

@Composable
private fun RodTrack(
    shown: () -> Float,
    at: () -> Duration,
    length: Duration?,
    seekTo: (Float) -> Unit,
    onDrag: (Float?) -> Unit,
    line: @Composable () -> Unit,
) {
    val name = stringResource(R.string.player_position)
    val resources = LocalResources.current
    val back = stringResource(R.string.player_back_ten)
    val forward = stringResource(R.string.player_forward_ten)
    val canSeek = length != null
    fun step(by: Duration) = length?.let { seekTo((shown() + (by / it).toFloat()).coerceIn(0f, 1f)) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ControlSize.Touch)
            .then(if (canSeek) Modifier.seekGestures(seekTo, onDrag) else Modifier)
            .semantics {
                contentDescription = name
                stateDescription = positionWords(resources, at(), length)
                progressBarRangeInfo = ProgressBarRangeInfo(shown(), 0f..1f)
                if (canSeek) {
                    setProgress { seekTo(it); true }
                    customActions = listOf(
                        CustomAccessibilityAction(back) { step(-TalkBackStep) != null },
                        CustomAccessibilityAction(forward) { step(TalkBackStep) != null },
                    )
                }
            }
            .then(if (canSeek) Modifier.keyboardSteps(::step).focusable() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        // Left to right in every language, as a song's time runs.
        Box(Modifier.padding(horizontal = PlayerGutter)) { line() }
    }
}

/** Dragging anywhere along the rod, or tapping it. Vertical drags are taken too, so they never close the player. */
private fun Modifier.seekGestures(seekTo: (Float) -> Unit, onDrag: (Float?) -> Unit): Modifier = this
    .pointerInput(seekTo) {
        detectTapGestures { seekTo(fraction(it.x, size.width)) }
    }
    .pointerInput(seekTo) {
        var last = 0f
        detectDragGestures(
            onDragStart = { last = fraction(it.x, size.width); onDrag(last) },
            onDragEnd = { onDrag(null); seekTo(last) },
            onDragCancel = { onDrag(null) },
        ) { change, _ ->
            change.consume()
            last = fraction(change.position.x, size.width)
            onDrag(last)
        }
    }

private fun PointerInputScope.fraction(x: Float, width: Int): Float {
    val inset = PlayerGutter.toPx()
    return ((x - inset) / (width - 2 * inset)).coerceIn(0f, 1f)
}

/** The arrow keys move the song 5 s. */
private fun Modifier.keyboardSteps(step: (Duration) -> Unit?): Modifier = onKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
    when (event.key) {
        Key.DirectionLeft -> step(-KeyStep) != null
        Key.DirectionRight -> step(KeyStep) != null
        else -> false
    }
}

/** The time played at the start, and the time left, with a minus, at the end; none left when the length is unknown. */
@Composable
private fun Times(at: () -> Duration, length: Duration?, modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    val now = at()
    Row(modifier.fillMaxWidth().clearAndSetSemantics { }) {
        Text(clock(now), style = OpenTuneType.PlayerSmall, color = colors.textSecondary)
        Spacer(Modifier.weight(1f))
        length?.let { remaining(now, it) }?.let { Text(it, style = OpenTuneType.PlayerSmall, color = colors.textSecondary) }
    }
}

/** "-2:15": what is left of [length] after [at], never less than nothing. */
internal fun remaining(at: Duration, length: Duration): String? {
    if (!length.isPositive()) return null
    return "-" + ((length - at).songLength() ?: "0:00")
}

/** What TalkBack says of the rod: "1:37 of 3:52". */
private fun positionWords(resources: Resources, at: Duration, length: Duration?): String {
    val now = clock(at)
    val total = length.songLength() ?: return now
    return resources.getString(R.string.player_position_of, now, total)
}

private fun clock(at: Duration?): String = at.songLength() ?: "0:00"

/**
 * Whether playback has reached the place the finger let go of: within a second and a half, since
 * playback reports its position only twice a second.
 */
internal fun caughtUp(actual: Float, target: Float, length: Duration): Boolean =
    abs(actual - target) * length.inWholeMilliseconds <= CAUGHT_UP_MILLIS

private const val HOLD_MILLIS = 2_000L
private const val CAUGHT_UP_MILLIS = 1_500L

/** The times sit close under the track, within the bottom of its touch target. */
private val TimesLift = (-8).dp
private val TalkBackStep = 10.seconds
private val KeyStep = 5.seconds
