package com.opentune.app.ui.feature.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * How far card [page] is from its place in view: 0 there, 1 a whole card before it, -1 a whole card
 * after it. Read it only while drawing, so a swipe composes nothing.
 */
internal fun PagerState.passed(page: Int): Float = (currentPage - page + currentPageOffsetFraction).coerceIn(-1f, 1f)

/** A card out of view stands a little back, keeping its place beside the one in view. */
internal fun Modifier.standsBack(pager: PagerState, page: Int, rtl: Boolean): Modifier = graphicsLayer {
    val passed = pager.passed(page)
    scaleX = 1f - (1f - BACK_SCALE) * abs(passed)
    scaleY = scaleX
    transformOrigin = TransformOrigin(if ((passed < 0f) != rtl) 0f else 1f, 0.5f)
}

/** The shade over a card out of view. */
internal fun Modifier.dimmedAway(pager: PagerState, page: Int): Modifier = drawWithContent {
    drawContent()
    drawRect(Color.Black, alpha = BACK_DIM * abs(pager.passed(page)))
}

/** The cover inside a card, a little wider than it, trailing behind the card as it is swiped. */
internal fun Modifier.trailing(pager: PagerState, page: Int, rtl: Boolean): Modifier = graphicsLayer {
    scaleX = COVER_SCALE
    scaleY = COVER_SCALE
    translationX = pager.passed(page) * size.width * (COVER_SCALE - 1f) / 2f * if (rtl) -1f else 1f
}

/** Where the carousel is: the current dot is longer. TalkBack reads the card's own position instead. */
@Composable
internal fun PageDots(pager: PagerState, count: Int, modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    val effects = OpenTuneTheme.effects
    Row(modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
        repeat(count) { page ->
            val current = page == pager.currentPage
            val width by animateDpAsState(if (current) DotLong else DotSize, Motion.fade(Motion.TAB_FADE, effects), label = "dot")
            Box(
                Modifier
                    .size(width, DotSize)
                    .background(if (current) colors.text else colors.textSecondary.copy(alpha = DOT_ALPHA), CircleShape),
            )
        }
    }
}

/** Left and right arrows move a card at a time, as a finger does. */
@Composable
internal fun Modifier.arrowKeys(pager: PagerState): Modifier {
    val scope = rememberCoroutineScope()
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    return onPreviewKeyEvent { event ->
        val step = when (event.key) {
            Key.DirectionRight -> forward
            Key.DirectionLeft -> -forward
            else -> return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown) {
            val target = (pager.currentPage + step).coerceIn(0, pager.pageCount - 1)
            if (target == pager.currentPage) return@onPreviewKeyEvent false
            scope.launch { pager.animateScrollToPage(target) }
        }
        true
    }
}

/**
 * A card's size. Upright, it is as wide as the room across less the peek, and a little taller than
 * wide. In a window wider than it is tall, the room between what stands above it and the dock
 * ([room]) sets its height, so it is seen whole, Play included, before anything is scrolled. It is
 * then a wide card, never lower than its words need at the user's text size ([fontScale]).
 */
internal fun featuredCardSize(across: Dp, windowHeight: Dp, room: Dp, fontScale: Float = 1f): DpSize =
    if (across > windowHeight) {
        val height = room.coerceIn(TurnedLeast * fontScale.coerceAtLeast(1f), TurnedMost)
        DpSize(min(max(height * TURNED_RATIO, TurnedWidth), across * 0.55f), height)
    } else {
        val width = across - Space.ScreenEdge - PeekRoom
        DpSize(width, min(width * CARD_RATIO, CardMost))
    }

private const val BACK_SCALE = 0.95f
private const val BACK_DIM = 0.25f
private const val COVER_SCALE = 1.08f

/** The next card shows this much at the end edge. */
private val PeekRoom = 48.dp
private const val CARD_RATIO = 1.12f
private val CardMost = 400.dp
private const val TURNED_RATIO = 1.45f

/** The words of a wide card and the room round them; its buttons stand beside them. */
private val TurnedLeast = 112.dp
private val TurnedWidth = 360.dp
private val TurnedMost = 300.dp
private val DotSize = 5.dp
private val DotLong = 14.dp
private const val DOT_ALPHA = 0.45f
