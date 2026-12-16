package com.opentune.app.ui.feature.queue

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.opentune.app.R
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.components.SongAction
import com.opentune.app.ui.components.SongMenu
import com.opentune.app.ui.feature.nowplaying.RepeatButton
import com.opentune.app.ui.feature.nowplaying.ShuffleButton
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.light.AmbientBackground
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.rememberAmbientLight
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** What the queue sheet does; each edit names its song, never a place in the list. */
@Immutable
class QueueActions(
    val onPlay: (QueueSong) -> Unit,
    val onPlayNext: (QueueSong) -> Unit,
    val onMove: (QueueMove, QueueSong) -> Unit,
    val onRemove: (QueueSong) -> Unit,
    val onShuffle: () -> Unit,
    val onRepeat: () -> Unit,
    val onClearQueue: () -> Unit,
    val onFindSong: () -> Unit,
    /** The sheet is going: a removal still waiting for Undo is completed. */
    val onLeave: () -> Unit,
)

/**
 * The queue, over the player: the playing song at the top over its own cover, and below it one
 * sheet of frost holding every other song. Pulling its top down, the Close lens or Back closes it.
 */
@Composable
fun QueueSheet(
    queue: QueueUiState,
    progress: () -> Float,
    light: CoverLight?,
    actions: QueueActions,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = queue.current ?: return
    val paneName = stringResource(R.string.queue_pane)
    LeavesWhenGone(actions.onLeave)
    BackHandler(onBack = onClose)
    AmbientBackground(rememberAmbientLight(light), modifier.fillMaxSize().semantics { paneTitle = paneName }) {
        CoverAbove(current)
        // Turned on its side, the navigation bar or a cutout can be at either edge: keep clear of both.
        Column(Modifier.fillMaxSize().windowInsetsPadding(SideInsets)) {
            NowPlayingHead(current, progress, onClose)
            GlassSurface(GlassKind.FROST, SheetShape, Modifier.fillMaxSize().padding(horizontal = SheetSide)) {
                Column(Modifier.fillMaxSize()) {
                    SheetHead(queue, actions)
                    QueueList(queue, actions, Modifier.weight(1f))
                }
            }
        }
    }
}

/** Closing the queue, leaving the player or leaving the app completes a removal waiting for Undo. */
@Composable
private fun LeavesWhenGone(onLeave: () -> Unit) {
    val leave by rememberUpdatedState(onLeave)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) leave() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            leave()
        }
    }
}

/** The playing song's cover across the top, fading into the light, darkened so white words read on it. */
@Composable
private fun CoverAbove(current: QueueSong) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(CoverHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.3f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                drawRect(Brush.verticalGradient(0f to TopShade, 0.4f to MiddleShade, 1f to Color.Transparent))
            },
    ) {
        Artwork(current.coverUrl, current.artist ?: current.title, Modifier.fillMaxSize())
    }
}

/** The song playing now, the Close lens and a thin line for how far it has played; pulling it down closes. */
@Composable
private fun NowPlayingHead(current: QueueSong, progress: () -> Float, onClose: () -> Unit) {
    val pullToClose = with(LocalDensity.current) { PullToClose.toPx() }
    var pulled by remember { mutableFloatStateOf(0f) }
    Column(
        Modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .draggable(
                state = rememberDraggableState { pulled += it },
                orientation = Orientation.Vertical,
                onDragStarted = { pulled = 0f },
                onDragStopped = { speed -> if (pulled > pullToClose || speed > FLICK) onClose() },
            ),
    ) {
        Row(
            modifier = Modifier.padding(start = Space.XLarge, end = Space.GlassEdge, top = Space.Small),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(current.coverUrl, current.artist ?: current.title, Modifier.size(HeadCover).clip(RoundedCornerShape(14.dp)))
            Column(Modifier.weight(1f)) {
                SongText(current.title, OpenTuneType.Song, color = Color.White)
                current.artist?.let { SongText(it, OpenTuneType.Artist, color = OnCover) }
            }
            GlassSurface(GlassKind.LENS, CircleShape, Modifier.size(ControlSize.Touch), contentAlignment = Alignment.Center) {
                RoundButton(R.drawable.ic_close, stringResource(R.string.queue_close), onClose, tint = Color.White)
            }
        }
        ThinRod(progress, Modifier.padding(horizontal = Space.XLarge, vertical = Space.Large))
    }
}

@Composable
private fun ThinRod(progress: () -> Float, modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(RodHeight)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = ROD_TRACK))
            .drawWithContent {
                drawRect(Color.White, size = size.copy(width = size.width * progress().coerceIn(0f, 1f)))
            }
            .clearAndSetSemantics { },
    )
}

/** "Up next" (or "Queue" while shuffled), shuffle, repeat and the queue's own menu. */
@Composable
private fun SheetHead(queue: QueueUiState, actions: QueueActions) {
    val colors = OpenTuneTheme.colors
    var options by remember { mutableStateOf(Options.NONE) }
    var optionsAt by remember { mutableStateOf<Rect?>(null) }
    Column(Modifier.padding(start = Space.XLarge - SheetSide + Space.Small, end = Space.Small, top = Space.Medium)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SongText(
                stringResource(if (queue.shuffled) R.string.queue_title_shuffled else R.string.queue_up_next),
                OpenTuneType.Section,
                modifier = Modifier.weight(1f).semantics { heading() },
                color = colors.text,
            )
            ShuffleButton(queue.shuffled, actions.onShuffle)
            RepeatButton(queue.repeat, actions.onRepeat)
            RoundButton(
                R.drawable.ic_more,
                stringResource(R.string.queue_options),
                { options = Options.MENU },
                Modifier.anchorsMenu { optionsAt = it },
            )
        }
        QueueNotice(queue)
    }
    when (options) {
        Options.MENU -> SongMenu(
            title = stringResource(R.string.queue_pane),
            artist = pluralStringResource(R.plurals.queue_songs_count, queue.songs, queue.songs),
            coverUrl = queue.current?.coverUrl,
            actions = listOf(SongAction(R.drawable.ic_clear_queue, stringResource(R.string.player_clear_queue)) { options = Options.CLEAR }),
            // The menu closes itself before it runs its item, so only a menu still open is closed here.
            onDismiss = { if (options == Options.MENU) options = Options.NONE },
            anchor = optionsAt,
        )
        Options.CLEAR -> ConfirmDialog(
            question = pluralStringResource(R.plurals.queue_clear_question, queue.songs, queue.songs),
            detail = stringResource(R.string.clear_queue_detail),
            confirm = stringResource(R.string.clear_queue_confirm),
            cancel = stringResource(R.string.queue_keep),
            onConfirm = actions.onClearQueue,
            onDismiss = { options = Options.NONE },
        )
        Options.NONE -> Unit
    }
}

private enum class Options { NONE, MENU, CLEAR }

private val SheetShape = RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp)
private val SheetSide = 10.dp
private val CoverHeight = 330.dp
private val HeadCover = 56.dp
private val RodHeight = 3.dp
private val PullToClose = 72.dp
private const val FLICK = 1_200f
private const val ROD_TRACK = 0.3f
private val TopShade = Color.Black.copy(alpha = 0.62f)
private val MiddleShade = Color.Black.copy(alpha = 0.5f)
private val OnCover = Color.White.copy(alpha = 0.9f)

private val SideInsets: WindowInsets
    @Composable get() = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
