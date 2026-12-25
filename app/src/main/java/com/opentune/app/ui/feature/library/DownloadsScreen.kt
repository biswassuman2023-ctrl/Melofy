package com.opentune.app.ui.feature.library

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.core.common.result.map
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadProblem
import com.opentune.app.domain.model.DownloadProgress
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongDownload
import com.opentune.app.domain.model.UserPlaylist
import com.opentune.app.domain.model.cover
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.LibraryRestore
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.components.SongSaving
import com.opentune.app.ui.glass.ThinRod
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** What is on the phone, and what is still on its way. */
@Immutable
data class DownloadsUi(
    val done: List<Song> = emptyList(),
    /** The one being fetched first, then those waiting, then those that failed. */
    val coming: List<SongDownload> = emptyList(),
    val progress: DownloadProgress? = null,
    val waitsForWifi: Boolean = false,
    /** The playlists and favourites kept on the phone. */
    val lists: List<DownloadedList> = emptyList(),
) {
    val isEmpty: Boolean get() = done.isEmpty() && coming.isEmpty()

    fun progressOf(download: SongDownload): DownloadProgress? = progress?.takeIf { it.songId == download.song.id && download.state == DownloadState.WAITING }
}

/** The kept lists with their names and covers, the newest playlist first and the favourites before them. */
private fun DownloadsRepository.keptLists(favourites: FavouritesRepository, playlists: UserPlaylistRepository): Flow<List<DownloadedList>> =
    combine(lists(), favourites.favourites(), playlists.playlists()) { kept, songs, all ->
        val stars = kept[DownloadOwner.Favourites]?.let { list ->
            DownloadedList(DownloadOwner.Favourites, null, songs.getOrNull().orEmpty().take(UserPlaylist.COVERS).map { it.song.cover() }, list)
        }
        val named = all.getOrNull().orEmpty().mapNotNull { playlist ->
            val owner = DownloadOwner.Playlist(playlist.id)
            kept[owner]?.let { DownloadedList(owner, playlist.name, playlist.covers, it) }
        }
        (listOfNotNull(stars) + named).filter { it.list.possible > 0 }
    }

internal fun DownloadsRepository.asUi(favourites: FavouritesRepository, playlists: UserPlaylistRepository): Flow<AppResult<DownloadsUi>> {
    val songs = downloads().map { read ->
        read.map { all ->
            val (done, coming) = all.partition { it.state == DownloadState.DONE }
            DownloadsUi(done.map { it.song }, coming.sortedBy { it.state == DownloadState.FAILED })
        }
    }
    return combine(songs, progress, waitsForWifi, keptLists(favourites, playlists)) { read, progress, waits, lists ->
        read.map { ui ->
            val (now, later) = ui.coming.partition { it.song.id == progress?.songId }
            ui.copy(coming = if (now.isEmpty()) ui.coming else now + later, progress = progress, waitsForWifi = waits, lists = lists)
        }
    }
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    downloads: DownloadsRepository,
    favourites: FavouritesRepository,
    playlists: UserPlaylistRepository,
    restore: LibraryRestore,
) :
    LibraryPageViewModel<DownloadsUi>(restore) {

    val ui: StateFlow<Loaded<DownloadsUi>> = shown { downloads.asUi(favourites, playlists) }
}

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    actions: FavouritesActions,
    onList: (DownloadOwner) -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    DownloadsContent(ui, actions, viewModel::retry, padding, modifier, onList)
}

/** The songs on the phone play as a list. One still to come says where it is; pressing it plays it from its source. */
@Composable
fun DownloadsContent(
    ui: Loaded<DownloadsUi>,
    actions: FavouritesActions,
    onRetry: () -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    onList: (DownloadOwner) -> Unit = {},
) {
    val menu = rememberRowMenu()
    val ready = (ui as? Loaded.Ready)?.value
    LibraryPage(stringResource(R.string.downloads_title), actions.onBack, padding, modifier) {
        when {
            ui == Loaded.Loading -> item(key = "loading") { LibraryLoading() }
            ready == null -> item(key = "failed") { LibraryFailed(onRetry, Modifier.padding(vertical = Space.Huge)) }
            ready.isEmpty -> item(key = "empty") {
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
                        ComingSongRow(download, ready, index, ready.coming.size, menu, { actions.onPlayFrom(listOf(download.song), download.song) }, Modifier.animateItem())
                    }
                }
                if (ready.lists.isNotEmpty()) {
                    item(key = "lists") {
                        ListHeading(stringResource(R.string.library_playlists))
                        DownloadedLists(ready.lists, onList)
                    }
                }
                if (ready.done.isNotEmpty()) {
                    if (ready.coming.isNotEmpty() || ready.lists.isNotEmpty()) item(key = "done") { ListHeading(stringResource(R.string.downloads_on_phone)) }
                    item(key = "play") { PlayButtons({ actions.onPlayAll(ready.done) }, { actions.onShuffle(ready.done) }) }
                    itemsIndexed(ready.done, key = { _, song -> song.id.value }, contentType = { _, _ -> "song" }) { index, song ->
                        LibrarySongRow(song, index, ready.done.size, menu, onPlay = { actions.onPlayFrom(ready.done, song) }, modifier = Modifier.animateItem())
                    }
                }
            }
        }
    }
    RowMenu(menu, actions.songs)
}

/** A song on its way, as a row: how much of it is here, on the thin line of light the dock shows time with. */
@Composable
private fun ComingSongRow(
    download: SongDownload,
    downloads: DownloadsUi,
    index: Int,
    count: Int,
    menu: RowMenuState,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = downloads.progressOf(download)
    LibrarySongRow(
        song = download.song,
        index = index,
        count = count,
        menu = menu,
        onPlay = onPlay,
        modifier = modifier,
        line = download.words(progress, downloads.waitsForWifi),
        length = progress?.share?.let { stringResource(R.string.download_share, (it * 100).toInt()) },
        under = progress?.let { { DownloadRod(it.share ?: 0f) } },
    )
}

@Composable
internal fun DownloadRod(share: Float) {
    // It is told four times a second, and glides between.
    val shown = animateFloatAsState(share, if (OpenTuneTheme.effects.lessMotion) snap() else tween(TOLD_EVERY_MILLIS, easing = LinearEasing), label = "download")
    ThinRod({ shown.value }, Modifier.padding(top = Space.Small).clearAndSetSemantics { })
}

private const val TOLD_EVERY_MILLIS = 250

@Composable
private fun ListHeading(text: String) = Text(
    text,
    style = OpenTuneType.Section,
    color = OpenTuneTheme.colors.text,
    modifier = Modifier.padding(start = Space.Small, top = Space.Large, bottom = Space.Medium).semantics { heading() },
)

@Composable
internal fun SongDownload.words(progress: DownloadProgress?, waitsForWifi: Boolean): String = when {
    state == DownloadState.FAILED -> stringResource(
        when (problem) {
            DownloadProblem.NOT_THERE -> R.string.download_not_there
            DownloadProblem.NO_SPACE -> R.string.download_no_space
            DownloadProblem.REFUSED, null -> R.string.download_refused
        },
    )
    progress == null -> stringResource(if (waitsForWifi) R.string.download_waiting_wifi else R.string.download_waiting)
    progress.size == null -> stringResource(R.string.download_running)
    else -> stringResource(R.string.download_running_of, progress.bytes.megabytes(), progress.size.megabytes())
}

@Composable
private fun Long.megabytes(): String = String.format(LocalLocale.current.platformLocale, "%.1f", this / 1_000_000f)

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
