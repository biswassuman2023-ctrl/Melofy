package com.opentune.app.ui.feature.importing

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.FileFilter
import com.opentune.app.domain.model.FileImport
import com.opentune.app.domain.model.FileSongState
import com.opentune.app.domain.model.FileSongs
import com.opentune.app.domain.model.FileStage
import com.opentune.app.domain.model.FileTask
import com.opentune.app.domain.model.FileTrack
import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.feature.library.LibraryFailed
import com.opentune.app.ui.feature.library.LibraryPage
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverWash
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space

@Immutable
class FileImportActions(
    val onBack: () -> Unit = {},
    val onRoute: (ImportRoute) -> Unit = {},
    val onChooseFile: () -> Unit = {},
    val onOpen: (String) -> Unit = {},
    val onClose: () -> Unit = {},
    val onLook: (String) -> Unit = {},
    val onPause: () -> Unit = {},
    val onLookAgain: (String) -> Unit = {},
    val onSave: (String) -> Unit = {},
    val onDiscard: (String) -> Unit = {},
    val onPick: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    val onPickAll: (String, Boolean) -> Unit = { _, _ -> },
    val onFilter: (FileFilter) -> Unit = {},
    val onMore: () -> Unit = {},
    val onChange: (FileTrack) -> Unit = {},
    val onSearch: (String) -> Unit = {},
    val onChoose: (String, Int, FoundSong) -> Unit = { _, _, _ -> },
    val onLeaveOut: (String, Int) -> Unit = { _, _ -> },
    val onPlaylist: (PlaylistId) -> Unit = {},
    val onSources: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

/** Playlists from Spotify's file. It is chosen in Android's own screen, so Melofy sees no other file. */
@Composable
internal fun FileImportScreen(viewModel: FileImportViewModel, page: ImportActions, padding: PaddingValues, modifier: Modifier = Modifier) {
    val step by viewModel.step.collectAsStateWithLifecycle()
    val light by viewModel.light.collectAsStateWithLifecycle()
    val files = rememberLauncherForActivityResult(OpenMultipleDocuments()) { chosen -> viewModel.read(chosen.map { it.toString() }) }
    val actions = remember(viewModel, page) {
        FileImportActions(
            onBack = { if (!viewModel.back()) page.onBack() },
            onRoute = viewModel::setRoute,
            onChooseFile = {
                try {
                    files.launch(READABLE)
                } catch (_: ActivityNotFoundException) {
                    // Some phones have no file screen at all; then nothing happens.
                }
            },
            onOpen = viewModel::open,
            onClose = viewModel::close,
            onLook = viewModel::look,
            onPause = viewModel::pause,
            onLookAgain = viewModel::lookAgain,
            onSave = viewModel::save,
            onDiscard = viewModel::discard,
            onPick = viewModel::pick,
            onPickAll = viewModel::pickAll,
            onFilter = viewModel::show,
            onMore = viewModel::more,
            onChange = viewModel::startChoosing,
            onSearch = viewModel::search,
            onChoose = viewModel::choose,
            onLeaveOut = viewModel::leaveOut,
            onPlaylist = {
                page.onPlaylist(it)
                viewModel.close()
            },
            onSources = page.onSources,
            onRetry = viewModel::retry,
        )
    }
    BackHandler(enabled = step is FileStep.Playlist || step is FileStep.Choosing || step is FileStep.Done) { viewModel.back() }
    FileImportContent(step, actions, padding, modifier, light)
}

/** One page that changes with the step: the file, a playlist of it, one song, and what came of it. */
@Composable
fun FileImportContent(
    step: FileStep,
    actions: FileImportActions,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    light: CoverLight? = null,
) = CoverWash(light, modifier.fillMaxSize()) {
    // The playlist's list stays where it was while one of its songs is chosen.
    val import = (step as? FileStep.Playlist)?.import?.id ?: (step as? FileStep.Choosing)?.import?.id
    val playlistList = key(import) { rememberLazyListState() }
    val otherList = key(step::class) { rememberLazyListState() }
    LibraryPage(
        title = stringResource(if (step is FileStep.Choosing) R.string.file_choose_title else R.string.link_title),
        onBack = actions.onBack,
        padding = padding,
        list = if (step is FileStep.Playlist) playlistList else otherList,
    ) {
        when (step) {
            FileStep.Unknown -> Unit
            FileStep.Failed -> item(key = "failed") { LibraryFailed(actions.onRetry, Modifier.padding(top = Space.XLarge)) }
            is FileStep.Files -> files(step, actions)
            is FileStep.Playlist -> playlist(step, actions)
            is FileStep.Choosing -> choosing(step, actions)
            is FileStep.Done -> done(step, actions)
        }
    }
}

private fun LazyListScope.files(step: FileStep.Files, actions: FileImportActions) {
    item(key = "route") { RouteChoice(ImportRoute.FILE, actions.onRoute) }
    item(key = "file") { FileForm(step, actions) }
    if (step.waiting.isNotEmpty()) {
        item(key = "waiting") { PartTitle(stringResource(R.string.file_waiting)) }
        imports("waiting", step.waiting, actions)
    }
    item(key = "how") { HowToGetIt() }
    if (step.past.isNotEmpty()) {
        item(key = "past") { PartTitle(stringResource(R.string.link_past)) }
        imports("past", step.past, actions)
    }
}

private fun LazyListScope.imports(key: String, imports: List<FileImport>, actions: FileImportActions) =
    itemsIndexed(imports, key = { _, import -> "$key:${import.id}" }) { index, import ->
        FileImportRow(import, index, imports.size) { actions.onOpen(import.id) }
    }

private fun LazyListScope.playlist(step: FileStep.Playlist, actions: FileImportActions) {
    val import = step.import
    item(key = "playlist") { PlaylistHead(import.name, import.artworkUrl, owner = null, source = stringResource(R.string.file_source)) }
    item(key = "progress") { FileProgress(import, step.work, actions) }
    item(key = "buttons") { FileButtons(step, actions) }
    item(key = "counts") { FileCounts(import) }
    item(key = "filters") { FileFilters(step, actions) }
    itemsIndexed(step.tracks, key = { _, track -> "track:${track.position}" }, contentType = { _, _ -> "track" }) { index, track ->
        FileTrackRow(track, index, step.tracks.size, import.stage, actions.takeUnless { step.work.isSaving(import) }, import.id)
    }
    if (step.tracks.size < import.songs.under(step.filter)) item(key = "more") { LaunchedEffect(step.tracks.size) { actions.onMore() } }
}

private fun LazyListScope.done(step: FileStep.Done, actions: FileImportActions) {
    val import = step.import
    item(key = "playlist") { PlaylistHead(import.name, import.artworkUrl, owner = null, source = stringResource(R.string.file_source)) }
    item(key = "result") { FileResult(import) }
    item(key = "buttons") {
        Buttons {
            import.playlist?.let { MainButton(stringResource(R.string.link_open_playlist), { actions.onPlaylist(it) }) }
            ChipButton(stringResource(R.string.link_another), actions.onClose)
        }
    }
    item(key = "counts") { FileCounts(import) }
    if (step.missing.isNotEmpty()) {
        item(key = "missing") { PartTitle(stringResource(R.string.file_not_added)) }
        itemsIndexed(step.missing, key = { _, track -> "track:${track.position}" }, contentType = { _, _ -> "track" }) { index, track ->
            FileTrackRow(track, index, step.missing.size, import.stage, actions = null, import = import.id)
        }
        val more = import.songs.missing - step.missing.size
        if (more > 0) item(key = "more") { Detail(pluralStringResource(R.plurals.import_more, more, more), Modifier.padding(top = Space.Small)) }
    }
    item(key = "forget") { Buttons(Modifier.padding(top = Space.Large)) { ChipButton(stringResource(R.string.link_forget), { actions.onDiscard(import.id) }) } }
}

internal fun com.opentune.app.domain.model.FileWork.isSaving(import: FileImport) = task == FileTask.SAVING && this.import == import.id

/** Many file apps don't know JSON by its own name. */
private val READABLE = arrayOf("application/zip", "application/x-zip-compressed", "application/json", "text/*", "application/octet-stream")

@Preview
@Composable
private fun FilePlaylistPreview() = OpenTuneTheme {
    val found = FoundSong(ProviderRef(ProviderId("youtube"), "a"), "Hollow", "Idris", "Rooms")
    val tracks = listOf(
        FileTrack(0, "Hollow", "Idris", "Rooms", FileSongState.MATCHED, match = found),
        FileTrack(1, "Amber", "Mere", null, FileSongState.CHECK, choices = listOf(found, found)),
        FileTrack(2, "Dune", "Low Signal", null, FileSongState.NOT_FOUND),
    )
    val import = FileImport("1", "Night Drive", FileStage.LOOKING, FileSongs(total = 3, matched = 1, ready = 1, toCheck = 1, notFound = 1))
    FileImportContent(FileStep.Playlist(import, tracks = tracks), FileImportActions(), PaddingValues())
}

@Preview
@Composable
private fun FilesPreview() = OpenTuneTheme { FileImportContent(FileStep.Files(), FileImportActions(), PaddingValues()) }
