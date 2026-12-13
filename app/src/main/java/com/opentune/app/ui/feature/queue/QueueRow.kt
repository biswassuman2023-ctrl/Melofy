package com.opentune.app.ui.feature.queue

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import com.opentune.app.R
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText

/** Where a row stands in the queue and what may be done to it. */
internal class RowState(
    val earlier: Boolean,
    val lifted: Boolean,
    val canMove: Boolean,
    /** Its place in the list, from 1, and the list's length, for TalkBack. */
    val position: Int,
    val of: Int,
)

/** Picking a song up by its handle, moving it, and putting it down. */
internal class QueueLift(val start: () -> Unit, val drag: (Float) -> Unit, val drop: () -> Unit)

/**
 * One queued song. Pressed, it plays; held, its menu opens; its handle moves it; swiped towards
 * the start edge, it leaves the queue (Undo can bring it back). Songs before the playing one are
 * dimmed. While shuffled the handle gives way to a menu button. TalkBack hears one row with its
 * place in the list and the menu's items as actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun QueueRow(
    song: QueueSong,
    rowState: RowState,
    menu: List<QueueRowAction>,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onMenu: (Rect?) -> Unit,
    lift: QueueLift?,
    offset: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = OpenTuneTheme.colors
    val effects = OpenTuneTheme.effects
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val earlierWords = stringResource(R.string.queue_earlier)
    val labels = menu.map { stringResource(it.label) }
    val swipe = rememberSwipeToRemove(enabled = !rowState.lifted, onRemove = onRemove)
    Box(
        modifier
            .zIndex(if (rowState.lifted) 1f else 0f)
            .graphicsLayer {
                translationY = offset()
                if (rowState.lifted && !effects.lessMotion) {
                    scaleX = Motion.LIFT_SCALE
                    scaleY = Motion.LIFT_SCALE
                }
                alpha = if (rowState.earlier && !rowState.lifted) EARLIER_ALPHA else 1f
            }
            .then(
                if (rowState.lifted) {
                    Modifier
                        .shadow(LiftShadow, LiftShape, ambientColor = colors.shade, spotColor = colors.shade)
                        .background(colors.solid, LiftShape)
                        .border(1.dp, colors.solidEdge, LiftShape)
                } else {
                    Modifier
                },
            )
            .onGloballyPositioned { bounds = Rect(it.positionOnScreen(), it.size.toSize()) },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().then(swipe.modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = ControlSize.Row)
                    .clip(RowShape)
                    .combinedClickable(
                        interactionSource = null,
                        indication = RowPress,
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.queue_play),
                        onClick = onPlay,
                        onLongClick = { onMenu(bounds) },
                    )
                    .semantics {
                        collectionItemInfo = CollectionItemInfo(rowState.position - 1, 1, 0, 1)
                        if (rowState.earlier) stateDescription = earlierWords
                        customActions = menu.mapIndexed { i, action -> CustomAccessibilityAction(labels[i]) { action.run(); true } }
                    }
                    .padding(start = Space8),
                horizontalArrangement = Arrangement.spacedBy(CoverGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(
                    song.coverUrl,
                    song.artist ?: song.title,
                    Modifier.size(CoverSize).clip(CoverShape).border(1.dp, colors.hairline, CoverShape),
                )
                Column(Modifier.weight(1f).padding(vertical = Space8)) {
                    SongText(song.title, OpenTuneType.Song, color = colors.text)
                    song.artist?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary) }
                }
            }
            if (lift != null) {
                Handle(song, lift)
            } else {
                RoundButton(
                    R.drawable.ic_more,
                    stringResource(R.string.search_more_for, song.title),
                    { onMenu(bounds) },
                    iconSize = MoreIcon,
                    tint = colors.textSecondary,
                )
            }
        }
    }
}

/** The handle: held and dragged, the song moves. TalkBack uses Move up and Move down instead. */
@Composable
private fun Handle(song: QueueSong, lift: QueueLift) {
    val colors = OpenTuneTheme.colors
    val current by rememberUpdatedState(lift)
    Box(
        modifier = Modifier
            .size(ControlSize.Touch)
            .pointerInput(song.id) {
                detectVerticalDragGestures(
                    onDragStart = { current.start() },
                    onDragEnd = { current.drop() },
                    onDragCancel = { current.drop() },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        current.drag(amount)
                    },
                )
            }
            .clearAndSetSemantics { testTag = HANDLE_TAG_PREFIX + song.id.value },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_drag_handle), contentDescription = null, tint = colors.textSecondary)
    }
}

/** A row's slide towards the start edge, which removes it once it has gone far or fast enough. */
private class SwipeToRemove(val modifier: Modifier)

@Composable
private fun rememberSwipeToRemove(enabled: Boolean, onRemove: () -> Unit): SwipeToRemove {
    val effects = OpenTuneTheme.effects
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val view = LocalView.current
    val edge = with(LocalDensity.current) { SwipeEdge.toPx() }
    val remove by rememberUpdatedState(onRemove)
    var slide by remember { mutableFloatStateOf(0f) }
    var left by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(0f) }
    var allowed by remember { mutableStateOf(false) }
    val spec = if (effects.lessMotion) snap<Float>() else tween(Motion.QUEUE_SLIDE)
    val modifier = Modifier
        .onGloballyPositioned {
            left = it.positionInWindow().x
            width = it.size.width.toFloat()
        }
        .graphicsLayer { translationX = if (rtl) -slide else slide }
        .draggable(
            state = rememberDraggableState { delta -> if (allowed) slide = (slide + delta).coerceAtMost(0f) },
            orientation = Orientation.Horizontal,
            enabled = enabled,
            reverseDirection = rtl,
            // A swipe that starts near the screen's edge belongs to Android's Back gesture.
            onDragStarted = { start -> allowed = swipeMayStart(left + start.x, view.rootView.width.toFloat(), edge) },
            onDragStopped = { speed ->
                val gone = allowed && (slide < -width * GONE_AT || speed < -FLING)
                animate(slide, if (gone) -width else 0f, animationSpec = spec) { value, _ -> slide = value }
                if (gone) remove()
            },
        )
    return SwipeToRemove(modifier)
}

/** A swipe that starts within [edge] of either side of the window belongs to Android's Back gesture. */
internal fun swipeMayStart(x: Float, windowWidth: Float, edge: Float): Boolean = x >= edge && x <= windowWidth - edge

/** Tests find a song's handle by this tag and its song id. */
internal const val HANDLE_TAG_PREFIX = "queue-handle-"

private val Space8 = 8.dp
private val CoverSize = 52.dp
private val CoverGap = 14.dp
private val CoverShape = RoundedCornerShape(Corner.Thumb)
private val MoreIcon = 22.dp
private val RowShape = RoundedCornerShape(14.dp)
private val RowPress = PressIndication(RowShape)
private val LiftShape = RoundedCornerShape(20.dp)
private val LiftShadow = 16.dp
private val SwipeEdge = 24.dp
private const val EARLIER_ALPHA = 0.7f
private const val GONE_AT = 0.35f
private const val FLING = 1_000f
