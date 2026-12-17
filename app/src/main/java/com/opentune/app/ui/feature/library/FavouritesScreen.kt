package com.opentune.app.ui.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.domain.model.Song
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** What the Favourites page can do. */
@Immutable
class FavouritesActions(
    val onBack: () -> Unit,
    val onPlayAll: (List<Song>) -> Unit,
    val onShuffle: (List<Song>) -> Unit,
    /** Plays the list from this song, in place of the queue. */
    val onPlayFrom: (List<Song>, Song) -> Unit,
    val songs: SongListActions,
)

@Composable
fun FavouritesScreen(viewModel: FavouritesViewModel, actions: FavouritesActions, padding: PaddingValues, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    FavouritesContent(ui, actions, viewModel::sortBy, viewModel::retry, padding, modifier)
}

@Composable
fun FavouritesContent(
    ui: Loaded<FavouritesUi>,
    actions: FavouritesActions,
    onSort: (FavouritesSort) -> Unit,
    onRetry: () -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val menu = rememberRowMenu()
    val list = rememberLazyListState()
    var sorting by rememberSaveable { mutableStateOf(false) }
    val ready = (ui as? Loaded.Ready)?.value
    ready?.let { StartsAtTheTop(it.sort) { list.scrollToItem(0) } }
    LibraryPage(stringResource(R.string.library_favourites), actions.onBack, padding, modifier, list) {
        when {
            ui == Loaded.Loading -> item(key = "loading") { LibraryLoading() }
            ready == null -> item(key = "failed") { LibraryFailed(onRetry, Modifier.padding(vertical = Space.Huge)) }
            ready.songs.isEmpty() -> item(key = "empty") {
                LibraryNotice(
                    stringResource(R.string.favourites_empty_title),
                    stringResource(R.string.favourites_empty_detail),
                    Modifier.padding(vertical = Space.Huge),
                )
            }
            else -> {
                item(key = "play") {
                    PlayButtons({ actions.onPlayAll(ready.songs) }, { actions.onShuffle(ready.songs) }) {
                        val order = stringResource(ready.sort.label)
                        val spoken = stringResource(R.string.favourites_sort) + ", " + order
                        ChipButton(order, { sorting = true }, Modifier.semantics { contentDescription = spoken }, icon = R.drawable.ic_sort)
                        ListDownloadChip(DownloadOwner.Favourites, actions.songs.saving)
                    }
                }
                itemsIndexed(ready.songs, key = { _, song -> song.id.value }, contentType = { _, _ -> "song" }) { index, song ->
                    LibrarySongRow(song, index, ready.songs.size, menu, onPlay = { actions.onPlayFrom(ready.songs, song) })
                }
            }
        }
    }
    RowMenu(menu, actions.songs)
    if (sorting && ready != null) SortDialog(ready.sort, onSort) { sorting = false }
}

/** Another order begins at its first song, not wherever the list was. */
@Composable
private fun StartsAtTheTop(sort: FavouritesSort, scroll: suspend () -> Unit) {
    var shown by remember { mutableStateOf(sort) }
    LaunchedEffect(sort) {
        if (sort != shown) scroll()
        shown = sort
    }
}

internal val FavouritesSort.label: Int
    get() = when (this) {
        FavouritesSort.RECENTLY_ADDED -> R.string.sort_recently_added
        FavouritesSort.TITLE -> R.string.sort_title
        FavouritesSort.ARTIST -> R.string.sort_artist
        FavouritesSort.MOST_PLAYED -> R.string.sort_most_played
    }

/** One of the four orders. Choosing closes it. Solid, like every dialog. */
@Composable
private fun SortDialog(chosen: FavouritesSort, onSort: (FavouritesSort) -> Unit, onDismiss: () -> Unit) {
    val colors = OpenTuneTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.dialog_cancel), style = OpenTuneType.Song, color = colors.textSecondary) } },
        title = { Text(stringResource(R.string.favourites_sort), style = OpenTuneType.Section, color = colors.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                FavouritesSort.entries.forEach { sort ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(SortShape)
                            .selectable(sort == chosen, interactionSource = null, indication = SortPress, role = Role.RadioButton) {
                                onDismiss()
                                onSort(sort)
                            }
                            .padding(horizontal = Space.Small),
                        horizontalArrangement = Arrangement.spacedBy(Space.Large),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(ControlSize.Icon)) {
                            if (sort == chosen) Icon(painterResource(R.drawable.ic_check), null, tint = colors.text)
                        }
                        Text(stringResource(sort.label), style = OpenTuneType.Recent, color = colors.text)
                    }
                }
            }
        },
        shape = RoundedCornerShape(Corner.Dock),
        containerColor = colors.solid,
    )
}

private val SortShape = RoundedCornerShape(16.dp)
private val SortPress = PressIndication(SortShape)
