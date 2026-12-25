package com.opentune.app.ui.feature.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.artistLine
import com.opentune.app.ui.components.Anchor
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.boundsOnScreen
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space
import kotlin.math.abs
import kotlinx.coroutines.launch

/** What the songs found before can be asked to do. */
internal class FoundActions(
    val onPlay: (Song) -> Unit,
    val onMore: (Song, Rect?) -> Unit,
    /** The cover standing in front, whose light the page takes. */
    val onLookedAt: (String?) -> Unit,
)

/**
 * The songs picked from Search, standing side by side on still water: the one in front faces the
 * user, the others turn away, and each is mirrored below the line. Swiped through; pressing the
 * front one plays it, pressing another brings it to the front, holding one opens its menu.
 */
@Composable
internal fun FoundSongs(songs: List<Song>, actions: FoundActions, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val pager = rememberPagerState { songs.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager, songs) {
        snapshotFlow { pager.settledPage }.collect { actions.onLookedAt(songs.getOrNull(it)?.artwork?.url) }
    }
    Column(modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.search_found_before),
            style = OpenTuneType.Section,
            color = colors.text,
            modifier = Modifier.padding(start = Space.Small, top = Space.Small, bottom = Space.Large).semantics { heading() },
        )
        BoxWithConstraints(Modifier.toTheEdges()) {
            val side = coverSide(maxWidth)
            Waterline(Modifier.offset(y = side + LineGap))
            HorizontalPager(
                state = pager,
                pageSize = PageSize.Fixed(side),
                contentPadding = PaddingValues(horizontal = (maxWidth - side) / 2),
                pageSpacing = side * OVERLAP,
                beyondViewportPageCount = 1,
                key = { songs[it].id.value },
            ) { page ->
                Standing(
                    song = songs[page],
                    side = side,
                    inFront = page == pager.currentPage,
                    onPress = { if (page == pager.currentPage) actions.onPlay(songs[page]) else scope.launch { pager.animateScrollToPage(page) } },
                    onPlay = { actions.onPlay(songs[page]) },
                    onMore = { actions.onMore(songs[page], it) },
                    // The front one lies over its neighbours.
                    modifier = Modifier.zIndex(-abs(page - pager.currentPage).toFloat()).turned(pager, page, OpenTuneTheme.effects.lessMotion),
                )
            }
        }
        Names(songs.getOrNull(pager.currentPage))
    }
}

/** One cover and its reflection. TalkBack hears one button, which plays. */
@Composable
private fun Standing(
    song: Song,
    side: Dp,
    inFront: Boolean,
    onPress: () -> Unit,
    onPlay: () -> Unit,
    onMore: (Rect?) -> Unit,
    modifier: Modifier,
) {
    val anchor = remember { Anchor() }
    val more = stringResource(R.string.search_more_for, song.title)
    val spoken = listOfNotNull(song.title, song.artistLine).joinToString(", ")
    Column(modifier) {
        Box(
            Modifier
                .size(side)
                .onGloballyPositioned { anchor.bounds = it.boundsOnScreen() }
                .combinedClickable(interactionSource = null, indication = CoverPress, onLongClick = { onMore(anchor.bounds) }, onClick = onPress)
                .clearAndSetSemantics {
                    contentDescription = spoken
                    role = Role.Button
                    onClick { onPlay(); true }
                    customActions = listOf(CustomAccessibilityAction(more) { onMore(anchor.bounds); true })
                },
        ) {
            Cover(song, Modifier.size(side))
            if (inFront) PlayMark(Modifier.align(Alignment.BottomEnd).padding(Space.Medium))
        }
        Reflection(song, side)
    }
}

@Composable
private fun Cover(song: Song, modifier: Modifier) = Artwork(
    song.artwork?.url,
    song.artistLine ?: song.title,
    modifier.clip(CoverShape).border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.06f))), CoverShape),
)

@Composable
private fun PlayMark(modifier: Modifier) = Box(modifier.size(44.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp).offset(x = 1.dp), tint = Color.Black)
}

/** The foot of the cover upside down, gone a short way below the line. */
@Composable
private fun Reflection(song: Song, side: Dp) {
    val strength = if (OpenTuneTheme.colors.isDark) 0.42f else 0.30f
    Box(
        Modifier
            .padding(top = LineGap * 2)
            .size(width = side, height = side * REFLECTED)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = strength), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }
            .clipToBounds()
            .clearAndSetSemantics { },
    ) {
        Cover(song, Modifier.wrapContentHeight(Alignment.Top, unbounded = true).size(side).graphicsLayer { scaleY = -1f })
    }
}

/** The line the covers stand on, brightest under the one in front. */
@Composable
private fun Waterline(modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    Spacer(
        modifier.fillMaxWidth().height(1.5.dp).background(
            Brush.horizontalGradient(0f to Color.Transparent, 0.2f to colors.hairline, 0.5f to colors.light, 0.8f to colors.hairline, 1f to Color.Transparent),
        ),
    )
}

/** The front song's name. TalkBack has heard it on the cover. */
@Composable
private fun Names(song: Song?) {
    val effects = OpenTuneTheme.effects
    AnimatedContent(
        targetState = song,
        transitionSpec = { fadeIn(Motion.fade(Motion.LESS_MOTION_FADE, effects)) togetherWith fadeOut(Motion.fade(Motion.FIELD_ICON, effects)) using null },
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxWidth().offset(y = -Space.Medium).clearAndSetSemantics { },
        label = "found",
    ) { shown ->
        if (shown != null) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SongText(shown.title, OpenTuneType.TopResult.copy(textAlign = TextAlign.Center), color = OpenTuneTheme.colors.text, maxLines = 2)
                shown.artistLine?.let { SongText(it, OpenTuneType.TopArtist.copy(textAlign = TextAlign.Center), color = OpenTuneTheme.colors.textSecondary) }
            }
        }
    }
}

/** Turned away from the middle, and smaller, the further it stands from it. Less motion keeps them facing. */
private fun Modifier.turned(pager: PagerState, page: Int, lessMotion: Boolean): Modifier = graphicsLayer {
    val away = ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-2f, 2f)
    val scale = 1f - 0.16f * abs(away).coerceAtMost(1.4f)
    scaleX = scale
    scaleY = scale
    // They shrink towards the line they stand on.
    transformOrigin = TransformOrigin(0.5f, 1f / (1f + REFLECTED))
    alpha = 1f - 0.28f * abs(away)
    if (!lessMotion) {
        cameraDistance = 11f * density
        rotationY = away * 34f
    }
}

/** Past the list's own margins, so the covers come in from the edges of the screen. */
private fun Modifier.toTheEdges(): Modifier = layout { measurable, constraints ->
    val margin = Space.Large.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + 2 * margin, maxWidth = constraints.maxWidth + 2 * margin))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-margin, 0) }
}

/** Large, but never so large in a low window that the name falls off it. */
@Composable
private fun coverSide(width: Dp): Dp {
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return minOf(width * 0.56f, height * 0.36f, 280.dp)
}

private const val OVERLAP = -0.16f
private const val REFLECTED = 0.34f
private val LineGap = 3.dp
private val CoverShape = RoundedCornerShape(Corner.Slab)
private val CoverPress = PressIndication(CoverShape, shrinks = true)
