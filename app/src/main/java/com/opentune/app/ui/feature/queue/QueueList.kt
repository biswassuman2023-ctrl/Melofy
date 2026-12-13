package com.opentune.app.ui.feature.queue

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.opentune.app.R
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.components.SongAction
import com.opentune.app.ui.components.SongMenu
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.launch

/**
 * The songs placed before the playing one (dimmed, above, reached by scrolling up) and the songs
 * after it, keyed by song. A song is moved within its own part only: moving one across the playing
 * song would change what has been played, which only Play next does on purpose.
 */
@Composable
internal fun QueueList(queue: QueueUiState, actions: QueueActions, modifier: Modifier = Modifier) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = queue.earlier.size)
    val mover = rememberMover(list, queue, actions)
    var menu by remember { mutableStateOf<RowMenu?>(null) }
    BackHandler(enabled = mover.lifted != null) { mover.cancel() }
    val effects = OpenTuneTheme.effects
    val earlier = mover.shown(Part.EARLIER, queue.earlier)
    val upcoming = mover.shown(Part.UPCOMING, queue.upcoming)
    val total = earlier.size + upcoming.size
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + MessageRoom
    LazyColumn(
        state = list,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = RowSide, end = RowSide - Space.Small, top = Space.Small, bottom = bottom),
        userScrollEnabled = mover.lifted == null,
    ) {
        fun section(part: Part, songs: List<QueueSong>, startsAt: Int) {
            items(songs, key = { it.id.value }) { song ->
                val index = songs.indexOf(song)
                QueueRow(
                    song = song,
                    rowState = RowState(
                        earlier = part == Part.EARLIER,
                        lifted = mover.lifted == song.id,
                        canMove = queue.canRearrange,
                        position = startsAt + index + 1,
                        of = total,
                    ),
                    menu = menuActions(queue, part, songs, song, actions, mover),
                    onPlay = { actions.onPlay(song) },
                    onRemove = { actions.onRemove(song) },
                    onMenu = { at -> menu = RowMenu(song, at, part) },
                    lift = mover.liftFor(song, part),
                    offset = { if (mover.lifted == song.id) mover.offset else 0f },
                    modifier = when {
                        mover.lifted == song.id -> Modifier
                        effects.lessMotion -> Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
                        else -> Modifier.animateItem(
                            fadeInSpec = tween(Motion.QUEUE_SLIDE),
                            placementSpec = tween(Motion.QUEUE_GAP),
                            fadeOutSpec = tween(Motion.QUEUE_SLIDE),
                        )
                    },
                )
            }
        }
        section(Part.EARLIER, earlier, 0)
        section(Part.UPCOMING, upcoming, earlier.size)
        item(key = END_KEY) { QueueEnd(queue, actions) }
    }
    menu?.let { open ->
        val songs = if (open.part == Part.EARLIER) queue.earlier else queue.upcoming
        RowMenuPanel(
            title = open.song.title,
            artist = open.song.artist,
            coverUrl = open.song.coverUrl,
            actions = menuActions(queue, open.part, songs, open.song, actions, mover),
            onDismiss = { menu = null },
            anchor = open.at,
        )
    }
}

/** The menu's items, which are also the row's TalkBack actions. */
private fun menuActions(
    queue: QueueUiState,
    part: Part,
    songs: List<QueueSong>,
    song: QueueSong,
    actions: QueueActions,
    mover: Mover,
): List<QueueRowAction> {
    val index = songs.indexOf(song)
    if (queue.shuffled) {
        // Melofy doesn't know the shuffled order, so it can't put a song next or move it: only
        // playing it now or taking it out do what they say.
        return listOf(
            QueueRowAction(R.drawable.ic_play, R.string.queue_play_now) { actions.onPlay(song) },
            QueueRowAction(R.drawable.ic_clear_queue, R.string.queue_remove) { actions.onRemove(song) },
        )
    }
    return buildList {
        val alreadyNext = part == Part.UPCOMING && index == 0
        if (!alreadyNext) add(QueueRowAction(R.drawable.ic_play_next, R.string.queue_play_next) { actions.onPlayNext(song) })
        if (queue.canRearrange && index > 0) add(QueueRowAction(R.drawable.ic_move_up, R.string.queue_move_up) { mover.step(song, part, -1) })
        if (queue.canRearrange && index < songs.lastIndex) {
            add(QueueRowAction(R.drawable.ic_move_down, R.string.queue_move_down) { mover.step(song, part, 1) })
        }
        add(QueueRowAction(R.drawable.ic_clear_queue, R.string.queue_remove) { actions.onRemove(song) })
    }
}

@Composable
private fun RowMenuPanel(title: String, artist: String?, coverUrl: String?, actions: List<QueueRowAction>, onDismiss: () -> Unit, anchor: Rect?) =
    SongMenu(
        title = title,
        artist = artist,
        coverUrl = coverUrl,
        actions = actions.map { SongAction(it.icon, stringResource(it.label), it.run) },
        onDismiss = onDismiss,
        anchor = anchor,
    )

/** After the last song: what happens next, and a way to add more. */
@Composable
private fun QueueEnd(queue: QueueUiState, actions: QueueActions) {
    val colors = OpenTuneTheme.colors
    when {
        queue.endsHere -> Column(Modifier.padding(start = Space.Small, top = Space.XLarge, end = Space.Large)) {
            Text(stringResource(R.string.queue_last_song_title), style = OpenTuneType.Title, color = colors.text)
            Text(
                stringResource(R.string.queue_last_song_detail),
                style = OpenTuneType.Body,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = Space.Medium, bottom = Space.XLarge - 2.dp),
            )
            MainButton(stringResource(R.string.queue_find_song), actions.onFindSong)
        }
        !queue.shuffled && queue.repeat == RepeatMode.ALL -> Text(
            stringResource(R.string.queue_starts_again),
            style = OpenTuneType.Artist,
            color = colors.textSecondary,
            modifier = Modifier.padding(start = Space.Small, top = Space.Large),
        )
        else -> Spacer(Modifier.height(1.dp))
    }
}

/** Why rearranging is off: shuffle chooses the order, or playback can't be reached right now. */
@Composable
internal fun QueueNotice(queue: QueueUiState) {
    val colors = OpenTuneTheme.colors
    val text = when {
        queue.status == QueueStatus.CONNECTING -> R.string.queue_reconnecting
        queue.shuffled -> R.string.queue_shuffled_note
        else -> return
    }
    Row(
        modifier = Modifier
            .padding(end = Space.Large, bottom = Space.Small)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Space.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (queue.status == QueueStatus.CONNECTING) {
            Icon(painterResource(R.drawable.ic_offline), null, Modifier.size(20.dp).clearAndSetSemantics { }, tint = colors.warning)
        }
        Text(stringResource(text), style = OpenTuneType.Artist, color = colors.textSecondary)
    }
}

internal enum class Part { EARLIER, UPCOMING }

private class RowMenu(val song: QueueSong, val at: Rect?, val part: Part)

/** One item of a row's menu and of its TalkBack actions. */
internal class QueueRowAction(val icon: Int, val label: Int, val run: () -> Unit)

/**
 * Moving a song by dragging its handle. While a song is lifted its part of the list is shown in
 * the order the finger has made; the move is sent once it is dropped, and Back puts it back.
 */
@Stable
internal class Mover(
    private val list: LazyListState,
    private val haptics: HapticFeedback,
    private val edge: Float,
) {
    var queue: QueueUiState = QueueUiState()
    var actions: QueueActions? = null
    var lifted by mutableStateOf<SongId?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    private var part = Part.UPCOMING
    private var working by mutableStateOf<List<QueueSong>>(emptyList())
    private var original: List<QueueSong> = emptyList()

    /**
     * Where the lifted song will be laid out after a swap. Until the list has laid it out there (or a
     * frame has passed), its positions are from before the swap, and judging by them would swap it
     * straight back: touches can come faster than frames.
     */
    private var awaitingLayoutAt: Int? = null

    fun shown(of: Part, songs: List<QueueSong>): List<QueueSong> = if (lifted != null && of == part) working else songs

    fun liftFor(song: QueueSong, of: Part): QueueLift? = if (!queue.canRearrange) null else QueueLift(
        start = { start(song, of) },
        drag = ::dragBy,
        drop = ::drop,
    )

    private fun start(song: QueueSong, of: Part) {
        part = of
        original = if (of == Part.EARLIER) queue.earlier else queue.upcoming
        working = original
        offset = 0f
        awaitingLayoutAt = null
        lifted = song.id
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun dragBy(delta: Float) {
        if (lifted == null) return
        offset += delta
        swapIfPassed()
    }

    /** Called every frame while lifted: near the list's top or bottom, the list scrolls under the song. */
    suspend fun scrollNearEdges() {
        while (lifted != null) {
            awaitFrame()
            awaitingLayoutAt = null
            val info = list.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == lifted?.value } ?: continue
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
        val id = lifted ?: return
        val items = list.layoutInfo.visibleItemsInfo
        val item = items.firstOrNull { it.key == id.value } ?: return
        awaitingLayoutAt?.let { expected -> if (item.offset != expected) return else awaitingLayoutAt = null }
        val centre = item.offset + offset + item.size / 2f
        val keys = working.map { it.id.value }
        val target = items.firstOrNull { it.key != id.value && it.key in keys && centre >= it.offset && centre < it.offset + it.size } ?: return
        val from = working.indexOfFirst { it.id == id }
        val to = working.indexOfFirst { it.id.value == target.key }
        if (from < 0 || to < 0) return
        // The list keeps its first visible song in place; a lifted song swapping with it would
        // scroll the list instead, so the scroll position is held.
        if (list.firstVisibleItemIndex == item.index || list.firstVisibleItemIndex == target.index) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        working = working.toMutableList().apply { add(to, removeAt(from)) }
        offset += item.offset - target.offset
        awaitingLayoutAt = target.offset
    }

    private fun drop() {
        val id = lifted ?: return
        val song = working.firstOrNull { it.id == id }
        val to = working.indexOfFirst { it.id == id }
        lifted = null
        offset = 0f
        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        if (song != null) send(song, to)
    }

    /** Back while a song is lifted drops it where it started. */
    fun cancel() {
        lifted = null
        offset = 0f
    }

    /** Move up or Move down, from the menu or TalkBack. */
    fun step(song: QueueSong, of: Part, by: Int) {
        part = of
        original = if (of == Part.EARLIER) queue.earlier else queue.upcoming
        send(song, original.indexOf(song) + by)
    }

    private fun send(song: QueueSong, to: Int) {
        val move = moveWithin(
            queue = queueOrder(),
            region = original.map { it.id },
            regionStartsAfter = if (part == Part.EARLIER) null else queue.current?.id,
            song = song.id,
            to = to,
        ) ?: return
        actions?.onMove?.invoke(move, song)
    }

    private fun queueOrder(): List<SongId> =
        queue.earlier.map { it.id } + listOfNotNull(queue.current?.id) + queue.upcoming.map { it.id }

    private companion object {
        const val SCROLL_SPEED = 18f
    }
}

@Composable
private fun rememberMover(list: LazyListState, queue: QueueUiState, actions: QueueActions): Mover {
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { ScrollEdge.toPx() }
    val mover = remember(list, haptics, edge) { Mover(list, haptics, edge) }
    mover.queue = queue
    mover.actions = actions
    val lifted = mover.lifted != null
    LaunchedEffect(mover, lifted) { if (lifted) mover.scrollNearEdges() }
    return mover
}

/** Where a row is on screen, for the menu to open beside it. */
internal fun Modifier.anchorsMenu(onPlaced: (Rect) -> Unit): Modifier =
    onGloballyPositioned { onPlaced(Rect(it.positionOnScreen(), it.size.toSize())) }

private const val END_KEY = "end"
private val RowSide = 16.dp
private val MessageRoom = 96.dp
private val ScrollEdge = ControlSize.Row
