package com.opentune.app.ui.components

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import com.opentune.app.R
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlinx.coroutines.android.awaitFrame

/** Picking a row up by its handle, moving it, and putting it down. */
internal class RowLift(val start: () -> Unit, val drag: (Float) -> Unit, val drop: () -> Unit)

/**
 * Moving a row of a lazy list by dragging its handle. While one is lifted, its list is shown in the
 * order the finger has made ([working]). [keyOf] must give the key the list itself uses for the row.
 */
@Stable
internal class ListMover<T : Any>(
    private val list: LazyListState,
    private val haptics: HapticFeedback,
    private val edge: Float,
    private val keyOf: (T) -> Any,
) {
    var lifted by mutableStateOf<T?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    var working by mutableStateOf<List<T>>(emptyList())
        private set
    private var original: List<T> = emptyList()
    private var onDropped: (T, List<T>, Int) -> Unit = { _, _, _ -> }

    /**
     * Where the lifted row will be laid out after a swap. Until the list has laid it out there (or a
     * frame has passed), its positions are from before the swap, and judging by them would swap it
     * straight back: touches can come faster than frames.
     */
    private var awaitingLayoutAt: Int? = null

    /** Lifts [item] out of [among]; when it is put down, [onDropped] hears the item, [among] and its new place there. */
    fun start(item: T, among: List<T>, onDropped: (T, List<T>, Int) -> Unit) {
        original = among
        working = among
        this.onDropped = onDropped
        offset = 0f
        awaitingLayoutAt = null
        lifted = item
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun dragBy(delta: Float) {
        if (lifted == null) return
        offset += delta
        swapIfPassed()
    }

    /** Runs while a row is lifted: near the list's top or bottom, the list scrolls under it. */
    suspend fun scrollNearEdges() {
        while (lifted != null) {
            awaitFrame()
            awaitingLayoutAt = null
            val info = list.layoutInfo
            val key = lifted?.let(keyOf)
            val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: continue
            val top = item.offset + offset
            val bottom = top + item.size
            val speed = when {
                top < info.viewportStartOffset + edge -> -SCROLL_SPEED
                bottom > info.viewportEndOffset - edge -> SCROLL_SPEED
                else -> 0f
            }
            if (speed != 0f) {
                val moved = list.scrollBy(speed)
                offset += moved
                swapIfPassed()
            }
        }
    }

    private fun swapIfPassed() {
        val id = lifted?.let(keyOf) ?: return
        val items = list.layoutInfo.visibleItemsInfo
        val item = items.firstOrNull { it.key == id } ?: return
        awaitingLayoutAt?.let { expected -> if (item.offset != expected) return else awaitingLayoutAt = null }
        val centre = item.offset + offset + item.size / 2f
        val keys = working.mapTo(HashSet(), keyOf)
        val target = items.firstOrNull { it.key != id && it.key in keys && centre >= it.offset && centre < it.offset + it.size } ?: return
        val from = working.indexOfFirst { keyOf(it) == id }
        val to = working.indexOfFirst { keyOf(it) == target.key }
        if (from < 0 || to < 0) return
        // The list keeps its first visible row in place; a lifted row swapping with it would
        // scroll the list instead, so the scroll position is held.
        if (list.firstVisibleItemIndex == item.index || list.firstVisibleItemIndex == target.index) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        working = working.toMutableList().apply { add(to, removeAt(from)) }
        offset += item.offset - target.offset
        awaitingLayoutAt = target.offset
    }

    fun drop() {
        val item = lifted ?: return
        val to = working.indexOfFirst { keyOf(it) == keyOf(item) }
        lifted = null
        offset = 0f
        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        if (to >= 0) onDropped(item, original, to)
    }

    /** Puts the lifted row back where it was. */
    fun cancel() {
        lifted = null
        offset = 0f
    }

    private companion object {
        const val SCROLL_SPEED = 18f
    }
}

@Composable
internal fun <T : Any> rememberListMover(list: LazyListState, keyOf: (T) -> Any): ListMover<T> {
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { ControlSize.Row.toPx() }
    val mover = remember(list, haptics, edge) { ListMover(list, haptics, edge, keyOf) }
    val lifted = mover.lifted != null
    LaunchedEffect(mover, lifted) { if (lifted) mover.scrollNearEdges() }
    return mover
}

/** The handle: held and dragged, the row moves. TalkBack uses Move up and Move down instead. */
@Composable
internal fun DragHandle(key: String, lift: RowLift, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(lift)
    Box(
        modifier = modifier
            .size(ControlSize.Touch)
            .pointerInput(key) {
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
            .clearAndSetSemantics { testTag = HANDLE_TAG_PREFIX + key },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_drag_handle), contentDescription = null, tint = OpenTuneTheme.colors.textSecondary)
    }
}

/** Tests find a row's handle by this tag and its key. */
internal const val HANDLE_TAG_PREFIX = "queue-handle-"
