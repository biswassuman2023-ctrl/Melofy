package com.opentune.app.ui.feature.library

import com.opentune.app.ui.components.ActionPlace
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.components.SongAction
import com.opentune.app.ui.theme.Space

/** What the Recently played page can do. */
@Immutable
class RecentlyPlayedActions(
    val onBack: () -> Unit,
    val onPlayNow: (Song) -> Unit,
    val onRemove: (Song) -> Unit,
    val onClear: () -> Unit,
    val songs: SongListActions,
)

@Composable
fun RecentlyPlayedScreen(viewModel: RecentlyPlayedViewModel, actions: RecentlyPlayedActions, padding: PaddingValues, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    RecentlyPlayedContent(ui, actions, viewModel::retry, padding, modifier)
}

@Composable
fun RecentlyPlayedContent(
    ui: Loaded<List<Song>>,
    actions: RecentlyPlayedActions,
    onRetry: () -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val menu = rememberRowMenu()
    var askingToClear by rememberSaveable { mutableStateOf(false) }
    val songs = (ui as? Loaded.Ready)?.value
    val removeLabel = stringResource(R.string.history_remove_song)
    fun extra(song: Song) = listOf(SongAction(R.drawable.ic_clear_queue, removeLabel, ActionPlace.REMOVE) { actions.onRemove(song) })
    LibraryPage(
        title = stringResource(R.string.library_recently_played),
        onBack = actions.onBack,
        padding = padding,
        modifier = modifier,
        headButton = {
            if (!songs.isNullOrEmpty()) {
                RoundButton(R.drawable.ic_delete, stringResource(R.string.history_clear), { askingToClear = true })
            }
        },
    ) {
        when {
            ui == Loaded.Loading -> item(key = "loading") { LibraryLoading() }
            songs == null -> item(key = "failed") { LibraryFailed(onRetry, Modifier.padding(vertical = Space.Huge)) }
            songs.isEmpty() -> item(key = "empty") {
                LibraryNotice(
                    stringResource(R.string.history_empty_title),
                    stringResource(R.string.history_empty_detail),
                    Modifier.padding(vertical = Space.Huge),
                )
            }
            else -> {
                item(key = "gap") { Spacer(Modifier.height(Space.Large)) }
                itemsIndexed(songs, key = { _, song -> song.id.value }, contentType = { _, _ -> "song" }) { index, song ->
                    LibrarySongRow(song, index, songs.size, menu, onPlay = { actions.onPlayNow(song) }, extra = extra(song))
                }
            }
        }
    }
    RowMenu(menu, actions.songs, ::extra)
    if (askingToClear && !songs.isNullOrEmpty()) {
        ClearHistoryDialog(songs.size, actions.onClear) { askingToClear = false }
    }
}

/** Also asked in Settings. */
@Composable
internal fun ClearHistoryDialog(songs: Int, onClear: () -> Unit, onDismiss: () -> Unit) = ConfirmDialog(
    question = stringResource(R.string.history_clear_question),
    detail = pluralStringResource(R.plurals.history_clear_detail, songs, songs),
    confirm = stringResource(R.string.search_clear_recent_confirm),
    cancel = stringResource(R.string.search_cancel),
    onConfirm = onClear,
    onDismiss = onDismiss,
)
