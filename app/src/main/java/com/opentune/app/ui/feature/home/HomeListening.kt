package com.opentune.app.ui.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.songLength
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/**
 * The song the queue is on, its cover across the top fading into the light, with its name resting
 * where the cover ends. [heroHeight] is how far the cover reaches; [top] is the status bar.
 */
@Composable
internal fun ListeningHero(
    stage: HomeStage.Listening,
    greeting: Greeting,
    heroHeight: Dp,
    top: Dp,
    actions: HomeActions,
) {
    Box(Modifier.fillMaxWidth()) {
        HeroCover(stage.song, Modifier.fillMaxWidth().height(heroHeight))
        HeroLayout(minHeight = heroHeight - CoverTail, gap = Space.XLarge) {
            Column(Modifier.padding(top = top + Space.Small), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                HomeTop(onCover = true, onSearch = actions.onSearch, onSettings = actions.onSettings)
                GreetingText(greeting, onCover = true)
            }
            NowPlayingLine(stage, actions.onTogglePlay)
        }
    }
}

/**
 * Two children: the first at the top, the second resting on [minHeight] but never closer than [gap]
 * below the first (large text).
 */
@Composable
private fun HeroLayout(minHeight: Dp, gap: Dp, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val (above, below) = measurables.map { it.measure(loose) }
        val belowTop = maxOf(minHeight.roundToPx() - below.height, above.height + gap.roundToPx())
        layout(constraints.maxWidth, belowTop + below.height) {
            above.place(0, 0)
            below.place(0, belowTop)
        }
    }
}

/** The cover, masked to fade out, darkened at the top so white words read on it, then the field's colour under the name. */
@Composable
private fun HeroCover(song: HomeSong, modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    val band = colors.field.copy(alpha = if (colors.isDark) BAND_DARK else BAND_LIGHT)
    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.40f to Color.Black, 0.84f to Color.Transparent), blendMode = BlendMode.DstIn)
                drawRect(Brush.verticalGradient(0f to TopShade, 0.30f to MiddleShade, 0.62f to Color.Transparent))
                drawRect(Brush.verticalGradient(0.45f to Color.Transparent, 0.72f to band, 1f to band.copy(alpha = 0f)))
            }
            .clearAndSetSemantics { },
    ) {
        Artwork(song.coverUrl, song.artist ?: song.title, Modifier.matchParentSize())
    }
}

/** "Left at 1:38" over the song's name, and Play beside it. */
@Composable
private fun NowPlayingLine(stage: HomeStage.Listening, onTogglePlay: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = Space.ScreenEdge, end = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
            Text(
                stage.now.text(),
                style = OpenTuneType.Artist,
                color = if (stage.now == NowState.Stopped) colors.error else colors.text,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            SongText(stage.song.title, OpenTuneType.Hero, color = colors.text, maxLines = 2, modifier = Modifier.semantics { heading() })
            stage.song.artist?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary, modifier = Modifier.padding(top = Space.XSmall)) }
        }
        PlayDisc(playing = stage.now == NowState.Playing || stage.now == NowState.Finding, onClick = onTogglePlay)
    }
}

@Composable
internal fun NowState.text(): String = when (this) {
    NowState.Playing -> stringResource(R.string.home_playing)
    NowState.Finding -> stringResource(R.string.player_finding_song)
    NowState.Stopped -> stringResource(R.string.player_press_play_to_retry)
    is NowState.Paused -> at.takeIf { it.isPositive() }.songLength()?.let { stringResource(R.string.home_left_at, it) }
        ?: stringResource(R.string.home_ready)
}

/** Play, or Pause once the user has asked for the song: solid, in the action colour. */
@Composable
private fun PlayDisc(playing: Boolean, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val label = stringResource(if (playing) R.string.player_pause else R.string.player_play)
    Box(
        Modifier
            .size(DiscSize)
            .clip(CircleShape)
            .background(colors.action)
            .clickable(interactionSource = null, indication = DiscPress, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
            null,
            Modifier.size(DiscIcon).offset(x = if (playing) 0.dp else 1.dp),
            tint = colors.onAction,
        )
    }
}

/** What follows the song: up to three covers in glass, and a line that names the next one. Pressing it opens the queue. */
@Composable
internal fun UpNextSection(next: HomeNext, onOpenQueue: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val title = stringResource(if (next is HomeNext.Shuffled) R.string.home_in_queue else R.string.queue_up_next)
    val line = next.line()
    val open = stringResource(R.string.queue_open)
    Column(modifier.fillMaxWidth()) {
        Text(
            title,
            style = OpenTuneType.Section,
            color = colors.text,
            modifier = Modifier.padding(horizontal = Space.ScreenEdge).semantics { heading() },
        )
        Column(
            Modifier
                .padding(top = Space.Medium)
                .fillMaxWidth()
                .clickable(interactionSource = null, indication = GroupPress, onClickLabel = open, role = Role.Button, onClick = onOpenQueue)
                .semantics(mergeDescendants = true) { contentDescription = line.spoken },
        ) {
            UpNextSlabs(next.covers, Modifier.padding(start = Space.ScreenEdge, top = Space.Small))
            Row(Modifier.padding(start = Space.ScreenEdge, end = Space.ScreenEdge, top = Space.Medium, bottom = Space.Small)) {
                SongText(line.first, OpenTuneType.Song, color = colors.text, modifier = Modifier.weight(1f, fill = false))
                line.rest?.let { Text(" $it", style = OpenTuneType.Artist, color = colors.textSecondary, maxLines = 1) }
            }
        }
    }
}

/** "Hollow then 5 more", or "6 songs, shuffled". */
private class NextLine(val first: String, val rest: String?) {
    val spoken: String get() = listOfNotNull(first, rest).joinToString(", ")
}

@Composable
private fun HomeNext.line(): NextLine = when (this) {
    is HomeNext.InOrder -> NextLine(
        covers.first().title,
        if (more > 0) pluralStringResource(R.plurals.home_then_more, more, more) else null,
    )
    is HomeNext.Shuffled -> NextLine(pluralStringResource(R.plurals.home_songs_shuffled, songs, songs), null)
}

/** The height the cover reaches below the song's name. */
internal val CoverTail = 60.dp

private val DiscSize = 64.dp
private val DiscIcon = 30.dp
private val DiscPress = PressIndication(CircleShape, shrinks = true)
private val GroupPress = PressIndication(RoundedCornerShape(26.dp), shrinks = false)

/** The fixed dark fade over a photo: the photo decides, not the theme. */
private val TopShade = Color.Black.copy(alpha = 0.66f)
private val MiddleShade = Color.Black.copy(alpha = 0.50f)
private const val BAND_DARK = 0.70f
private const val BAND_LIGHT = 0.90f
