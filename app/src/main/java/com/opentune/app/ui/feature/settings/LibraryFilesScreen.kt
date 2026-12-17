package com.opentune.app.ui.feature.settings

import android.content.ActivityNotFoundException
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.ImportState
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.domain.model.ImportedSong
import com.opentune.app.domain.model.PlaylistImport
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

@Immutable
class LibraryFilesActions(
    val onBack: () -> Unit,
    val onSaveCopy: () -> Unit,
    val onAddCopy: () -> Unit,
    val onSpotify: () -> Unit,
    val onStart: (String) -> Unit,
    val onStop: () -> Unit,
    val onLookAgain: (String) -> Unit,
    val onDiscard: (String) -> Unit,
)

/** The files are chosen in Android's own screen, so Melofy needs no permission for any other. */
@Composable
fun LibraryFilesScreen(viewModel: LibraryFilesViewModel, padding: PaddingValues, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val save = rememberLauncherForActivityResult(CreateDocument(JSON)) { it?.let { file -> viewModel.saveCopy(file.toString()) } }
    val add = rememberLauncherForActivityResult(OpenDocument()) { it?.let { file -> viewModel.addCopy(file.toString()) } }
    val spotify = rememberLauncherForActivityResult(OpenDocument()) { it?.let { file -> viewModel.readSpotify(file.toString()) } }
    val actions = LibraryFilesActions(
        onBack = onBack,
        onSaveCopy = { save.launchIfThere(COPY_NAME) },
        onAddCopy = { add.launchIfThere(READABLE) },
        onSpotify = { spotify.launchIfThere(READABLE) },
        onStart = viewModel::start,
        onStop = viewModel::stop,
        onLookAgain = viewModel::lookAgain,
        onDiscard = viewModel::discard,
    )
    LibraryFilesContent(ui, padding, actions, modifier)
}

@Composable
fun LibraryFilesContent(ui: LibraryFilesUi, padding: PaddingValues, actions: LibraryFilesActions, modifier: Modifier = Modifier) =
    SettingsPage(stringResource(R.string.files_title), padding, actions.onBack, modifier) {
        ui.told?.let { (task, outcome) -> Told(stringResource(words(task, outcome)), outcome != FileOutcome.DONE) }
        LinkRow(stringResource(R.string.files_save), stringResource(R.string.files_save_detail), actions.onSaveCopy, divided = false)
        LinkRow(stringResource(R.string.files_add), stringResource(R.string.files_add_detail), actions.onAddCopy)
        SectionTitle(stringResource(R.string.import_title))
        Note(stringResource(R.string.import_about))
        LinkRow(stringResource(R.string.import_choose), stringResource(R.string.import_choose_detail), actions.onSpotify, divided = false)
        ui.work.stopped?.let { Told(stringResource(it.words), trouble = true) }
        ui.imports.forEach { Import(it, running = ui.work.importing == it.id, actions) }
    }

/** One playlist of the file: how far it is, and what can be done with it. */
@Composable
private fun Import(import: PlaylistImport, running: Boolean, actions: LibraryFilesActions) {
    val colors = OpenTuneTheme.colors
    Column(Modifier.padding(top = Space.Large), verticalArrangement = Arrangement.spacedBy(Space.Small)) {
        SongText(import.name, style = OpenTuneType.Song, color = colors.text)
        Text(import.progress(running), style = OpenTuneType.Artist, color = colors.textSecondary)
        import.notFound.take(NAMED).forEach { SongText("${it.title}, ${it.artist}", style = OpenTuneType.Artist, color = colors.textSecondary) }
        val more = import.notFound.size - NAMED
        if (more > 0) Text(pluralStringResource(R.plurals.import_more, more, more), style = OpenTuneType.Artist, color = colors.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.Small), verticalArrangement = Arrangement.spacedBy(Space.Small)) {
            when {
                running -> ChipButton(stringResource(R.string.import_stop), actions.onStop)
                import.waiting > 0 ->
                    ChipButton(stringResource(if (import.waiting == import.songs.size) R.string.import_start else R.string.import_continue), { actions.onStart(import.id) })
                import.notFound.isNotEmpty() -> ChipButton(stringResource(R.string.import_look_again), { actions.onLookAgain(import.id) })
            }
            ChipButton(stringResource(R.string.import_discard), { actions.onDiscard(import.id) })
        }
    }
}

@Composable
private fun PlaylistImport.progress(running: Boolean): String {
    val all = songs.size
    val looked = all - waiting
    return when {
        running -> stringResource(R.string.import_running, looked, all)
        waiting == all -> pluralStringResource(R.plurals.library_songs, all, all)
        waiting > 0 -> stringResource(R.string.import_partly, looked, all)
        notFound.isEmpty() -> pluralStringResource(R.plurals.import_all_added, all, all)
        else -> stringResource(R.string.import_some_added, added, notFound.size)
    }
}

@Composable
private fun Told(text: String, trouble: Boolean) = Text(
    text,
    style = OpenTuneType.Body,
    color = if (trouble) OpenTuneTheme.colors.error else OpenTuneTheme.colors.text,
    modifier = Modifier.padding(vertical = Space.Small).semantics { liveRegion = LiveRegionMode.Polite },
)

private fun words(task: FileTask, outcome: FileOutcome): Int = when (outcome) {
    FileOutcome.DONE -> when (task) {
        FileTask.SAVE_COPY -> R.string.files_saved
        FileTask.ADD_COPY -> R.string.files_added
        FileTask.SPOTIFY -> R.string.import_read
    }
    FileOutcome.UNREADABLE -> if (task == FileTask.SAVE_COPY) R.string.files_not_saved else R.string.files_unreadable
    FileOutcome.NOT_THIS_KIND -> if (task == FileTask.SPOTIFY) R.string.import_wrong_file else R.string.files_wrong_file
    FileOutcome.NEWER -> R.string.files_newer
}

private val ImportStop.words: Int
    get() = when (this) {
        ImportStop.NO_ANSWER -> R.string.import_no_answer
        ImportStop.NO_SOURCE -> R.string.import_no_source
        ImportStop.NOT_SAVED -> R.string.import_not_saved
    }

/** Some phones have no file screen at all; then nothing happens. */
private fun <T> ManagedActivityResultLauncher<T, *>.launchIfThere(input: T) = try {
    launch(input)
} catch (_: ActivityNotFoundException) {
}

private const val JSON = "application/json"
private const val COPY_NAME = "melofy-library.json"

/** Many file apps don't know JSON by its own name. */
private val READABLE = arrayOf(JSON, "text/*", "application/octet-stream")

/** How many missing songs are named. */
private const val NAMED = 20

@Preview
@Composable
private fun LibraryFilesPreview() = OpenTuneTheme {
    val songs = listOf(
        ImportedSong("Hollow", "Idris", state = ImportState.ADDED),
        ImportedSong("Amber", "Mere", state = ImportState.NOT_FOUND),
    )
    LibraryFilesContent(
        LibraryFilesUi(listOf(PlaylistImport("1", "Night Drive", songs, null))),
        PaddingValues(),
        LibraryFilesActions({}, {}, {}, {}, {}, {}, {}, {}),
    )
}
