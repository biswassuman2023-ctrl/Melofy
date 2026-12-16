package com.opentune.app.ui.feature.lyrics

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.components.closesWhenPulledDown
import com.opentune.app.ui.feature.player.PlayerSong
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.DurationUnit

/** The song, the way to its words' timing ([onTiming], only for timed words) and Close; pulling it down closes. */
@Composable
internal fun LyricsHead(song: PlayerSong, onClose: () -> Unit, timingOpen: Boolean, onTiming: (() -> Unit)?) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier
            .closesWhenPulledDown(onClose)
            .fillMaxWidth()
            .padding(start = Space.ScreenEdge, end = Space.GlassEdge, top = Space.Small, bottom = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(song.coverUrl, song.artist ?: song.title, Modifier.size(HeadCover).clip(RoundedCornerShape(14.dp)))
        Column(Modifier.weight(1f)) {
            SongText(song.title, OpenTuneType.Song, color = colors.text)
            song.artist?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary) }
        }
        if (onTiming != null) {
            val state = stringResource(if (timingOpen) R.string.lyrics_timing_shown else R.string.lyrics_timing_hidden)
            RoundButton(
                icon = R.drawable.ic_lyrics_timing,
                label = stringResource(R.string.lyrics_timing),
                onClick = onTiming,
                modifier = Modifier
                    .background(if (timingOpen) colors.text.copy(alpha = OPEN_FILL) else Color.Transparent, CircleShape)
                    .semantics { stateDescription = state },
            )
        }
        GlassSurface(GlassKind.LENS, CircleShape, Modifier.size(ControlSize.Touch), contentAlignment = Alignment.Center) {
            RoundButton(R.drawable.ic_close, stringResource(R.string.lyrics_close), onClose)
        }
    }
}

/** Words that come too soon or too late for this recording can be moved a tenth of a second at a time. */
@Composable
internal fun TimingRow(offset: Duration, onShift: (Duration) -> Unit) {
    val colors = OpenTuneTheme.colors
    Column(Modifier.padding(horizontal = Space.ScreenEdge, vertical = Space.Small)) {
        Text(
            text = timingWords(offset),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = OpenTuneType.Artist,
            color = colors.textSecondary,
        )
        FlowRow(
            modifier = Modifier.padding(top = Space.Small),
            horizontalArrangement = Arrangement.spacedBy(Space.Small),
            verticalArrangement = Arrangement.spacedBy(Space.Small),
        ) {
            ChipButton(stringResource(R.string.lyrics_sooner), { onShift(-LyricsViewModel.OFFSET_STEP) })
            ChipButton(stringResource(R.string.lyrics_later), { onShift(LyricsViewModel.OFFSET_STEP) })
            if (offset != Duration.ZERO) ChipButton(stringResource(R.string.lyrics_timing_reset), { onShift(Duration.ZERO) })
        }
    }
}

@Composable
private fun timingWords(offset: Duration): String {
    if (offset == Duration.ZERO) return stringResource(R.string.lyrics_timing_as_given)
    val format = NumberFormat.getNumberInstance().apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }
    val seconds = format.format(abs(offset.toDouble(DurationUnit.SECONDS)))
    return stringResource(if (offset.isPositive()) R.string.lyrics_timing_later else R.string.lyrics_timing_sooner, seconds)
}

/** What stands in place of the words: being found, none, or out of reach. */
@Composable
internal fun LyricsNotice(stage: LyricsStage, onRetry: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val (title, detail) = stage.notice()
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.ScreenEdge, vertical = Space.Huge)
            .widthIn(max = NoticeWidth),
        verticalArrangement = Arrangement.spacedBy(Space.Large),
    ) {
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(Space.Medium),
        ) {
            Text(stringResource(title), style = OpenTuneType.Lyric, color = colors.text, modifier = Modifier.semantics { heading() })
            detail?.let { Text(stringResource(it), style = OpenTuneType.Body, color = colors.textSecondary) }
        }
        if (stage == LyricsStage.Unreachable) MainButton(stringResource(R.string.search_try_again), onRetry)
    }
}

private class NoticeWords(@param:StringRes val title: Int, @param:StringRes val detail: Int?) {
    operator fun component1() = title
    operator fun component2() = detail
}

private fun LyricsStage.notice() = when (this) {
    LyricsStage.Instrumental -> NoticeWords(R.string.lyrics_instrumental, R.string.lyrics_instrumental_detail)
    LyricsStage.NotFound -> NoticeWords(R.string.lyrics_none, R.string.lyrics_none_detail)
    LyricsStage.Unreachable -> NoticeWords(R.string.lyrics_unreachable, R.string.lyrics_unreachable_detail)
    else -> NoticeWords(R.string.lyrics_finding, null)
}

/** Tells where this stands in the window, so short messages can sit above it; null once it is gone. */
@Composable
internal fun Modifier.reportsTop(onPlaced: (Float?) -> Unit): Modifier {
    val report by rememberUpdatedState(onPlaced)
    DisposableEffect(Unit) { onDispose { report(null) } }
    return onGloballyPositioned { report(it.boundsInRoot().top) }
}

private val HeadCover = 56.dp
private val NoticeWidth = 440.dp
private const val OPEN_FILL = 0.12f
