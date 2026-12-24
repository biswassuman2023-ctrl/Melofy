package com.opentune.app.ui.feature.queue

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import com.opentune.app.ui.components.closesWhenPulledDown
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
 * The queue, over the top part of the player, whose controls stay below it: the playing song with
 * its star and More ([headEnd]), then "Queue" and every other song. Pulling its head down, the
 * player's queue button or Back closes it. Where the player still shows the song beside the queue,
 * [showsSong] is false and "Queue" is the head.
 */
@Composable
fun QueueSheet(
    queue: QueueUiState,
    actions: QueueActions,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    showsSong: Boolean = true,
    headEnd: @Composable () -> Unit = {},
) {
    val current = queue.current ?: return
    val paneName = stringResource(R.string.queue_pane)
    LeavesWhenGone(actions.onLeave)
    BackHandler(onBack = onClose)
    Column(modifier.semantics { paneTitle = paneName }) {
        if (showsSong) NowPlayingHead(current, headEnd, onClose)
        SheetHead(queue, actions, if (showsSong) Modifier else Modifier.closesWhenPulledDown(onClose))
        QueueList(queue, actions, Modifier.weight(1f))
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

/** The song playing now, small, with what can be done to it; pulling it down closes the queue. */
@Composable
private fun NowPlayingHead(current: QueueSong, headEnd: @Composable () -> Unit, onClose: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier
            .closesWhenPulledDown(onClose)
            .padding(start = Gutter, end = Gutter - DiscInset, top = Space.XSmall, bottom = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(current.coverUrl, current.artist ?: current.title, Modifier.size(HeadCover).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f)) {
            SongText(current.title, OpenTuneType.Song, color = colors.text)
            current.artist?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { headEnd() }
    }
}

/** "Queue" and the queue's own menu; shuffle and repeat are at the player's foot while the queue is open. */
@Composable
private fun SheetHead(queue: QueueUiState, actions: QueueActions, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    var options by remember { mutableStateOf(Options.NONE) }
    var optionsAt by remember { mutableStateOf<Rect?>(null) }
    Column(modifier.padding(start = Gutter, end = Gutter - RowInset)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SongText(
                stringResource(R.string.queue_heading),
                OpenTuneType.Section,
                modifier = Modifier.weight(1f).semantics { heading() },
                color = colors.text,
            )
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

private val HeadCover = 56.dp

/** The player's side margin, so the queue lines up with the controls below it. */
private val Gutter = 28.dp

/** The star and More are 32 discs in 48 targets; the options button a 24 glyph in 48. */
private val DiscInset = 8.dp
private val RowInset = 12.dp
