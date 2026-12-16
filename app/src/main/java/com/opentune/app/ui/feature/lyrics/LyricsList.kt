package com.opentune.app.ui.feature.lyrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.Lyrics
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space
import kotlin.time.Duration
import kotlinx.coroutines.delay

/**
 * The words. Timed ones keep the line being sung a third of the way down; scrolling stops that
 * until "Back to now" is pressed, or a few seconds pass while the song plays. While the screen is
 * explored by touch the list moves only when asked to.
 */
@Composable
internal fun LyricsList(ready: LyricsStage.Ready, time: () -> Duration?, playing: Boolean, onJump: (Duration) -> Unit, modifier: Modifier = Modifier) {
    val timeline = ready.timeline
    val exploring = rememberTouchExploration()
    val list = remember(ready) { LazyListState() }
    var following by remember(ready, exploring) { mutableStateOf(!exploring) }
    val reached by remember(ready) { derivedStateOf { time()?.let(timeline::reachedAt) } }
    val lit by remember(ready) { derivedStateOf { time()?.let(timeline::litAt).orEmpty() } }
    if (timeline.isTimed) {
        FollowsTheSong(list, reached, following)
        LaunchedEffect(following, list.isScrollInProgress, playing, exploring) {
            if (following || list.isScrollInProgress || !playing || exploring) return@LaunchedEffect
            delay(FOLLOW_AGAIN_MILLIS)
            following = true
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            modifier = Modifier
                .fillMaxSize()
                .testTag(LYRICS_LIST)
                .fadingAtEnds()
                .nestedScroll(remember(ready) { HandScroll { following = false } }),
            contentPadding = PaddingValues(
                start = SideRoom,
                end = SideRoom,
                top = if (timeline.isTimed) maxHeight / 3 else Space.XXLarge,
                bottom = if (timeline.isTimed) maxHeight * AFTER_LAST else Space.Huge,
            ),
        ) {
            itemsIndexed(timeline.rows) { index, row ->
                when (row) {
                    is LyricRow.Pause -> LyricPauseRow(row, time)
                    is LyricRow.Line -> LyricLineRow(row.line, index in lit, time, row.line.start?.let { start -> { following = true; onJump(start) } })
                }
            }
            item { Credits(ready.lyrics) }
        }
        AnimatedVisibility(
            visible = timeline.isTimed && !following,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = Space.Medium),
            enter = fadeIn(tween(Motion.LESS_MOTION_FADE)),
            exit = fadeOut(tween(Motion.LESS_MOTION_FADE)),
        ) {
            MainButton(stringResource(R.string.lyrics_back_to_now), { following = true })
        }
    }
}

/** Glides to the line reached. Opening, and a far jump, go there at once. */
@Composable
private fun FollowsTheSong(list: LazyListState, reached: Int?, following: Boolean) {
    val effects = OpenTuneTheme.effects
    var placed by remember(list) { mutableStateOf(false) }
    LaunchedEffect(list, reached, following) {
        if (!following) return@LaunchedEffect
        list.goTo(reached ?: 0, effects, atOnce = !placed)
        placed = reached != null || placed
    }
}

private suspend fun LazyListState.goTo(row: Int, effects: EffectsPolicy, atOnce: Boolean) {
    val shown = layoutInfo.visibleItemsInfo.firstOrNull { it.index == row }
    if (atOnce || effects.lessMotion || shown == null) return scrollToItem(row)
    // The list's room above its first line is a third of its height, so an offset of 0 is there.
    animateScrollBy(shown.offset.toFloat(), tween(Motion.LYRIC_GLIDE, easing = FastOutSlowInEasing))
}

/** Tells when a finger (or a wheel) scrolls the words; [onScroll] must not consume anything. */
private class HandScroll(private val onScroll: () -> Unit) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y != 0f) onScroll()
        return Offset.Zero
    }
}

/** Who the words come from, as each source asks, with links to its pages. */
@Composable
private fun Credits(lyrics: Lyrics) {
    val pages = LocalUriHandler.current
    // A phone without a browser can't open a page; that is no reason to stop.
    fun open(page: String) {
        runCatching { pages.openUri(page) }
    }
    val credit = lyrics.credit
    Column(Modifier.padding(start = Space.Medium, top = Space.XXLarge, bottom = Space.Large)) {
        ChipButton(stringResource(R.string.lyrics_from, lyrics.sourceName), { credit.sourceUrl?.let(::open) })
        credit.contributor?.let { name ->
            ChipButton(
                stringResource(R.string.lyrics_added_by, name),
                { (credit.contributorUrl ?: credit.sourceUrl)?.let(::open) },
                Modifier.padding(top = Space.Small),
            )
        }
    }
}

/** Words fade out at both ends, so none is cut by the song above or the rod below. */
private fun Modifier.fadingAtEnds(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = (EndFade.toPx() / size.height).coerceAtMost(0.5f)
        val ends = Brush.verticalGradient(0f to Color.Transparent, fade to Color.Black, 1f - fade to Color.Black, 1f to Color.Transparent)
        drawRect(ends, blendMode = BlendMode.DstIn)
    }

/** For tests to find the words by. */
internal const val LYRICS_LIST = "lyrics"

/** With the words' own inset, 24 from the sides. */
private val SideRoom = 12.dp
private val EndFade = 28.dp
private const val AFTER_LAST = 0.45f
private const val FOLLOW_AGAIN_MILLIS = 5_000L
