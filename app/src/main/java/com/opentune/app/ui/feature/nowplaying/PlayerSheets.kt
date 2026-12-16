package com.opentune.app.ui.feature.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.feature.lyrics.LyricsActions
import com.opentune.app.ui.feature.lyrics.LyricsStage
import com.opentune.app.ui.feature.lyrics.LyricsUiState
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme

/** What can be opened over the player; null where there is nothing to open. */
@Immutable
internal class PlayerWays(
    /** Something is open over the player, so the player itself is hidden from TalkBack. */
    val covered: Boolean,
    val onQueue: (() -> Unit)?,
    val onLyrics: (() -> Unit)?,
    /** The playing song's words, once they are there to be shown above the control glass. */
    val line: LyricLineSource?,
)

/** All that the player's one line of lyrics needs. */
@Immutable
internal class LyricLineSource(
    val state: LyricsUiState,
    val ready: LyricsStage.Ready,
    val actions: LyricsActions,
    val onOpen: () -> Unit,
)

/** The queue or the lyrics over the player: it rises 60 and fades in, and fades out going down; with less motion it only fades. */
@Composable
internal fun OverThePlayer(open: Boolean, content: @Composable () -> Unit) {
    val effects = OpenTuneTheme.effects
    val rise = with(LocalDensity.current) { Rise.roundToPx() }
    val opening = tween<Float>(if (effects.lessMotion) Motion.LESS_MOTION_FADE else Motion.SHEET_OPEN, easing = RiseEasing)
    val closing = tween<Float>(if (effects.lessMotion) Motion.LESS_MOTION_FADE else Motion.SHEET_CLOSE)
    AnimatedVisibility(
        visible = open,
        enter = if (effects.lessMotion) fadeIn(opening) else fadeIn(opening) + slideInVertically(tween(Motion.SHEET_OPEN, easing = RiseEasing)) { rise },
        exit = if (effects.lessMotion) fadeOut(closing) else fadeOut(closing) + slideOutVertically(tween(Motion.SHEET_CLOSE)) { rise },
    ) {
        content()
    }
}

/** What is open over the player decides where short messages sit. */
@Composable
internal fun TellsTheSheet(sheet: PlayerSheetState, queueShown: Boolean, lyricsShown: Boolean) {
    DisposableEffect(sheet, queueShown, lyricsShown) {
        sheet.queueOpen = queueShown
        sheet.lyricsOpen = lyricsShown
        onDispose {
            sheet.queueOpen = false
            sheet.lyricsOpen = false
        }
    }
}

private val Rise = 60.dp
private val RiseEasing = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)
