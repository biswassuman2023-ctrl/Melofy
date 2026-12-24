package com.opentune.app.ui.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.PlaylistContents
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.UserPlaylist
import com.opentune.app.ui.components.Anchor
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.components.DragHandle
import com.opentune.app.ui.components.ListMover
import com.opentune.app.ui.components.NameDialog
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.components.RowLift
import com.opentune.app.ui.components.SongAction
import com.opentune.app.ui.components.SongMenu
import com.opentune.app.ui.components.boundsOnScreen
import com.opentune.app.ui.components.rememberListMover
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space
import kotlinx.coroutines.delay

/** What a playlist's page can do. */
@Immutable
class PlaylistActions(
    val onBack: () -> Unit,
    val onPlayAll: (UserPlaylist, List<Song>) -> Unit,
    val onShuffle: (UserPlaylist, List<Song>) -> Unit,
    /** Plays the list from this song, in place of the queue. */
    val onPlayFrom: (UserPlaylist, List<Song>, Song) -> Unit,
    val onRename: (UserPlaylist, String) -> Unit,
    val onDelete: (UserPlaylist) -> Unit,
    val onRemove: (UserPlaylist, Song) -> Unit,
    /** Puts the song right after another, or first when that is null. */
    val onMove: (UserPlaylist, Song, SongId?) -> Unit,
    val onFindSong: () -> Unit,
    val songs: SongListActions,
    /** Looks whether an imported playlist changed where it came from. */
    val onCheck: (UserPlaylist) -> Unit = {},
)

@Composable
fun PlaylistScreen(viewModel: PlaylistViewModel, actions: PlaylistActions, padding: PaddingValues, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val imported by viewModel.imported.collectAsStateWithLifecycle()
    PlaylistContent(ui, actions, viewModel::retry, padding, modifier, imported)
}

/**
 * One playlist, in the user's order. A song is moved by its handle, or with Move up and Move down
 * from its menu and TalkBack's actions.
 */
@Composable
fun PlaylistContent(
    ui: Loaded<PlaylistContents?>,
    actions: PlaylistActions,
    onRetry: () -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    /** Whether there is something it can be compared with. */
    imported: Boolean = false,
) {
    val contents = (ui as? Loaded.Ready)?.value
    val list = rememberLazyListState()
    val mover = rememberListMover<Song>(list) { it.id.value }
    val order = rememberShownOrder(contents?.songs.orEmpty())
    val songs = if (mover.lifted != null) mover.working else order.songs
    val menu = rememberRowMenu()
    var options by remember { mutableStateOf(false) }
    val optionsAt = remember { Anchor() }
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    BackHandler(enabled = mover.lifted != null) { mover.cancel() }

    val words = MoveWords(stringResource(R.string.queue_move_up), stringResource(R.string.queue_move_down), stringResource(R.string.playlist_remove_song))
    fun move(playlist: UserPlaylist, song: Song, among: List<Song>, to: Int) {
        val others = among - song
        if (to == among.indexOf(song) || to !in 0..others.size) return
        order.show(others.toMutableList().apply { add(to, song) })
        actions.onMove(playlist, song, others.getOrNull(to - 1)?.id)
    }
    fun extra(song: Song): List<SongAction> {
        val playlist = contents?.playlist ?: return emptyList()
        val index = songs.indexOf(song)
        return listOfNotNull(
            SongAction(R.drawable.ic_move_up, words.up) { move(playlist, song, songs, index - 1) }.takeIf { index > 0 },
            SongAction(R.drawable.ic_move_down, words.down) { move(playlist, song, songs, index + 1) }.takeIf { index in 0 until songs.lastIndex },
            SongAction(R.drawable.ic_clear_queue, words.remove) { actions.onRemove(playlist, song) },
        )
    }

    LibraryPage(
        title = contents?.playlist?.name.orEmpty(),
        onBack = actions.onBack,
        padding = padding,
        modifier = modifier,
        list = list,
        scrolls = mover.lifted == null,
        headButton = {
            if (contents != null) {
                RoundButton(
                    R.drawable.ic_more,
                    stringResource(R.string.playlist_options),
                    { options = true },
                    Modifier.onGloballyPositioned { optionsAt.bounds = it.boundsOnScreen() },
                )
            }
        },
    ) {
        when {
            ui == Loaded.Loading -> item(key = "loading") { LibraryLoading() }
            ui == Loaded.Failed -> item(key = "failed") { LibraryFailed(onRetry, Modifier.padding(vertical = Space.Huge)) }
            contents == null -> item(key = "gone") {
                LibraryNotice(stringResource(R.string.playlist_gone_title), stringResource(R.string.playlist_gone_detail), Modifier.padding(vertical = Space.Huge))
            }
            contents.songs.isEmpty() -> item(key = "empty") {
                LibraryNotice(
                    stringResource(R.string.playlist_empty_title),
                    stringResource(R.string.playlist_empty_detail),
                    Modifier.padding(vertical = Space.Huge),
                    action = stringResource(R.string.queue_find_song),
                    onAction = actions.onFindSong,
                )
            }
            else -> {
                item(key = "play") {
                    PlayButtons({ actions.onPlayAll(contents.playlist, songs) }, { actions.onShuffle(contents.playlist, songs) }) {
                        ListDownloadChip(DownloadOwner.Playlist(contents.playlist.id), actions.songs.saving)
                    }
                }
                itemsIndexed(songs, key = { _, song -> song.id.value }, contentType = { _, _ -> "song" }) { index, song ->
                    val lifted = mover.lifted?.id == song.id
                    LibrarySongRow(
                        song = song,
                        index = index,
                        count = songs.size,
                        menu = menu,
                        onPlay = { actions.onPlayFrom(contents.playlist, songs, song) },
                        modifier = if (lifted) Modifier.liftedBy(mover) else Modifier,
                        extra = extra(song),
                        handle = {
                            DragHandle(
                                song.id.value,
                                RowLift(
                                    start = { mover.start(song, songs) { moved, among, to -> move(contents.playlist, moved, among, to) } },
                                    drag = mover::dragBy,
                                    drop = mover::drop,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
    RowMenu(menu, actions.songs, ::extra)
    if (contents != null) {
        if (options) {
            SongMenu(
                title = contents.playlist.name,
                artist = pluralStringResource(R.plurals.library_songs, contents.playlist.songCount, contents.playlist.songCount),
                coverUrl = contents.playlist.covers.firstOrNull()?.url,
                actions = listOfNotNull(
                    SongAction(R.drawable.ic_refresh, stringResource(R.string.refresh_title)) { actions.onCheck(contents.playlist) }.takeIf { imported },
                    SongAction(R.drawable.ic_edit, stringResource(R.string.playlist_rename)) { asking = Asking.NAME },
                    SongAction(R.drawable.ic_delete, stringResource(R.string.playlist_delete)) { asking = Asking.DELETE },
                ),
                onDismiss = { options = false },
                anchor = optionsAt.bounds,
            )
        }
        PlaylistDialogs(asking, contents.playlist, actions) { asking = null }
    }
}

private enum class Asking { NAME, DELETE }

private class MoveWords(val up: String, val down: String, val remove: String)

@Composable
private fun PlaylistDialogs(asking: Asking?, playlist: UserPlaylist, actions: PlaylistActions, onDismiss: () -> Unit) {
    when (asking) {
        Asking.NAME -> NameDialog(
            title = stringResource(R.string.playlist_rename),
            label = stringResource(R.string.playlist_name),
            confirm = stringResource(R.string.playlist_save),
            cancel = stringResource(R.string.dialog_cancel),
            onConfirm = { actions.onRename(playlist, it) },
            onDismiss = onDismiss,
            initial = playlist.name,
        )
        Asking.DELETE -> ConfirmDialog(
            question = stringResource(R.string.playlist_delete_question, playlist.name),
            detail = stringResource(R.string.playlist_delete_detail),
            confirm = stringResource(R.string.playlist_delete_confirm),
            cancel = stringResource(R.string.dialog_cancel),
            onConfirm = { actions.onDelete(playlist) },
            onDismiss = onDismiss,
        )
        null -> Unit
    }
}

/** The order on screen: the saved one, or the one just made until it has been saved. */
private class ShownOrder(saved: List<Song>, private val made: () -> List<Song>?, val show: (List<Song>) -> Unit) {
    private val savedSongs = saved
    val songs: List<Song> get() = made() ?: savedSongs
}

@Composable
private fun rememberShownOrder(saved: List<Song>): ShownOrder {
    var made by remember(saved) { mutableStateOf<List<Song>?>(null) }
    // A move that couldn't be saved changes nothing in the list: go back to it.
    LaunchedEffect(made) {
        if (made != null) {
            delay(SAVED_WITHIN_MILLIS)
            made = null
        }
    }
    return remember(saved) { ShownOrder(saved, { made }, { made = it }) }
}

/** The lifted row follows the finger, on a surface of its own above the others. */
@Composable
private fun Modifier.liftedBy(mover: ListMover<Song>): Modifier {
    val colors = OpenTuneTheme.colors
    val scale = if (OpenTuneTheme.effects.lessMotion) 1f else Motion.LIFT_SCALE
    return zIndex(1f)
        .graphicsLayer {
            translationY = mover.offset
            scaleX = scale
            scaleY = scale
        }
        .background(colors.solid, LiftShape)
        .border(1.dp, colors.solidEdge, LiftShape)
}

private val LiftShape = RoundedCornerShape(20.dp)
private const val SAVED_WITHIN_MILLIS = 2_000L
