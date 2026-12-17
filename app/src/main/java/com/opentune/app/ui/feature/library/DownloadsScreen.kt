package com.opentune.app.ui.feature.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.core.common.result.map
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadProblem
import com.opentune.app.domain.model.DownloadProgress
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongDownload
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.LibraryRestore
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.components.SongSaving
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

/** What is on the phone, and what is still on its way. */
@Immutable
data class DownloadsUi(val done: List<Song> = emptyList(), val coming: List<SongDownload> = emptyList(), val progress: DownloadProgress? = null)

@HiltViewModel
class DownloadsViewModel @Inject constructor(downloads: DownloadsRepository, restore: LibraryRestore) :
    LibraryPageViewModel<DownloadsUi>(restore) {

    val ui: StateFlow<Loaded<DownloadsUi>> = shown {
        combine(downloads.downloads(), downloads.progress) { read, progress ->
            read.map { all ->
                val (done, coming) = all.partition { it.state == DownloadState.DONE }
                DownloadsUi(done.map { it.song }, coming, progress)
            }
        }
    }
}

@Composable
fun DownloadsScreen(viewModel: DownloadsViewModel, actions: FavouritesActions, padding: PaddingValues, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    DownloadsContent(ui, actions, viewModel::retry, padding, modifier)
}

/** The songs on the phone play as a list. One still to come says where it is; pressing it plays it from its source. */
@Composable
fun DownloadsContent(
    ui: Loaded<DownloadsUi>,
    actions: FavouritesActions,
    onRetry: () -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val menu = rememberRowMenu()
    val ready = (ui as? Loaded.Ready)?.value
    LibraryPage(stringResource(R.string.downloads_title), actions.onBack, padding, modifier) {
        when {
            ui == Loaded.Loading -> item(key = "loading") { LibraryLoading() }
            ready == null -> item(key = "failed") { LibraryFailed(onRetry, Modifier.padding(vertical = Space.Huge)) }
            ready.done.isEmpty() && ready.coming.isEmpty() -> item(key = "empty") {
                LibraryNotice(
                    stringResource(R.string.downloads_empty_title),
                    stringResource(R.string.downloads_empty_detail),
                    Modifier.padding(vertical = Space.Huge),
                )
            }
            else -> {
                if (ready.coming.isNotEmpty()) {
                    item(key = "coming") { ListHeading(stringResource(R.string.downloads_coming)) }
                    itemsIndexed(ready.coming, key = { _, it -> it.song.id.value }, contentType = { _, _ -> "song" }) { index, download ->
                        LibrarySongRow(
                            song = download.song,
                            index = index,
                            count = ready.coming.size,
                            menu = menu,
                            onPlay = { actions.onPlayFrom(listOf(download.song), download.song) },
                            line = download.words(ready.progress),
                        )
                    }
                }
                if (ready.done.isNotEmpty()) {
                    item(key = "play") { PlayButtons({ actions.onPlayAll(ready.done) }, { actions.onShuffle(ready.done) }) }
                    itemsIndexed(ready.done, key = { _, song -> song.id.value }, contentType = { _, _ -> "song" }) { index, song ->
                        LibrarySongRow(song, index, ready.done.size, menu, onPlay = { actions.onPlayFrom(ready.done, song) })
                    }
                }
            }
        }
    }
    RowMenu(menu, actions.songs)
}

@Composable
private fun ListHeading(text: String) = Text(
    text,
    style = OpenTuneType.Section,
    color = OpenTuneTheme.colors.text,
    modifier = Modifier.padding(start = Space.Small, top = Space.Large, bottom = Space.Medium).semantics { heading() },
)

@Composable
private fun SongDownload.words(progress: DownloadProgress?): String = when {
    state == DownloadState.FAILED -> stringResource(
        when (problem) {
            DownloadProblem.NOT_THERE -> R.string.download_not_there
            DownloadProblem.NO_SPACE -> R.string.download_no_space
            DownloadProblem.REFUSED, null -> R.string.download_refused
        },
    )
    progress?.songId != song.id -> stringResource(R.string.download_waiting)
    progress.share == null -> stringResource(R.string.download_running)
    else -> stringResource(R.string.download_running_share, (progress.share * 100).roundToInt())
}

/** Keeps a whole list on the phone, or says how much of it is. Not there when none of its songs can be kept. */
@Composable
internal fun ListDownloadChip(owner: DownloadOwner, saving: SongSaving) {
    val flow = remember(saving, owner) { saving.listDownload(owner) }
    val list by flow.collectAsStateWithLifecycle(ListDownload())
    var asking by rememberSaveable { mutableStateOf(false) }
    if (!list.kept && list.possible == 0) return
    val words = when {
        !list.kept -> stringResource(R.string.list_download)
        list.done >= list.possible -> stringResource(R.string.list_downloaded)
        else -> stringResource(R.string.list_downloading, list.done, list.possible)
    }
    val spoken = if (list.kept) words + ". " + stringResource(R.string.list_remove_downloads) else words
    ChipButton(
        words,
        { if (list.kept) asking = true else saving.keepList(owner) },
        Modifier.semantics { contentDescription = spoken },
        icon = if (list.kept) R.drawable.ic_downloaded else R.drawable.ic_download,
    )
    if (asking) {
        ConfirmDialog(
            question = stringResource(R.string.list_remove_question),
            detail = stringResource(R.string.list_remove_detail),
            confirm = stringResource(R.string.downloads_remove_confirm),
            cancel = stringResource(R.string.dialog_cancel),
            onConfirm = { saving.releaseList(owner) },
            onDismiss = { asking = false },
        )
    }
}
