package com.opentune.app.ui.feature.settings

import android.content.ActivityNotFoundException
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.ui.mascot.CheerWhen
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

@Immutable
class LibraryFilesActions(
    val onBack: () -> Unit,
    val onSaveCopy: () -> Unit,
    val onAddCopy: () -> Unit,
    val onSpotify: () -> Unit,
)

/** The files are chosen in Android's own screen, so Melofy needs no permission for any other. */
@Composable
fun LibraryFilesScreen(viewModel: LibraryFilesViewModel, padding: PaddingValues, onSpotify: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val save = rememberLauncherForActivityResult(CreateDocument(JSON)) { it?.let { file -> viewModel.saveCopy(file.toString()) } }
    val add = rememberLauncherForActivityResult(OpenDocument()) { it?.let { file -> viewModel.addCopy(file.toString()) } }
    val actions = LibraryFilesActions(
        onBack = onBack,
        onSaveCopy = { save.launchIfThere(COPY_NAME) },
        onAddCopy = { add.launchIfThere(READABLE) },
        onSpotify = onSpotify,
    )
    LibraryFilesContent(ui, padding, actions, modifier)
}

@Composable
fun LibraryFilesContent(ui: LibraryFilesUi, padding: PaddingValues, actions: LibraryFilesActions, modifier: Modifier = Modifier) =
    SettingsPage(stringResource(R.string.files_title), padding, actions.onBack, modifier) {
        CheerWhen(ui.told?.second == FileOutcome.DONE)
        ui.told?.let { (task, outcome) -> Told(stringResource(words(task, outcome)), outcome != FileOutcome.DONE) }
        LinkRow(stringResource(R.string.files_save), stringResource(R.string.files_save_detail), actions.onSaveCopy, divided = false)
        LinkRow(stringResource(R.string.files_add), stringResource(R.string.files_add_detail), actions.onAddCopy)
        LinkRow(stringResource(R.string.import_title), stringResource(R.string.import_title_detail), actions.onSpotify, chevron = true)
    }

@Composable
private fun Told(text: String, trouble: Boolean) = Text(
    text,
    style = OpenTuneType.Body,
    color = if (trouble) OpenTuneTheme.colors.error else OpenTuneTheme.colors.text,
    modifier = Modifier.padding(vertical = Space.Small).semantics { liveRegion = LiveRegionMode.Polite },
)

private fun words(task: CopyTask, outcome: FileOutcome): Int = when (outcome) {
    FileOutcome.DONE -> if (task == CopyTask.SAVE_COPY) R.string.files_saved else R.string.files_added
    FileOutcome.UNREADABLE -> if (task == CopyTask.SAVE_COPY) R.string.files_not_saved else R.string.files_unreadable
    FileOutcome.NOT_THIS_KIND -> R.string.files_wrong_file
    FileOutcome.NEWER -> R.string.files_newer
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

@Preview
@Composable
private fun LibraryFilesPreview() = OpenTuneTheme {
    LibraryFilesContent(LibraryFilesUi(told = CopyTask.SAVE_COPY to FileOutcome.DONE), PaddingValues(), LibraryFilesActions({}, {}, {}, {}))
}
