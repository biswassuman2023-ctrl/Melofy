package com.opentune.app.ui.feature.refresh

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.opentune.app.domain.model.CannotCheck
import com.opentune.app.domain.model.LinkTrack
import com.opentune.app.domain.model.PlaylistChanges
import com.opentune.app.domain.model.PlaylistChoice
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.feature.importing.Buttons
import com.opentune.app.ui.feature.importing.Detail
import com.opentune.app.ui.feature.importing.PartTitle
import com.opentune.app.ui.feature.importing.TrackRow
import com.opentune.app.ui.feature.library.LibraryNotice
import com.opentune.app.ui.feature.library.LibraryPage
import com.opentune.app.ui.feature.settings.SwitchRow
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

@Immutable
class RefreshActions(
    val onBack: () -> Unit = {},
    val onCheck: () -> Unit = {},
    val onChoose: (PlaylistChoice) -> Unit = {},
    val onApply: () -> Unit = {},
    /** The page where a newer file from Spotify is chosen. */
    val onNewFile: () -> Unit = {},
    val onSources: () -> Unit = {},
)

@Composable
fun RefreshScreen(viewModel: RefreshViewModel, onBack: () -> Unit, onNewFile: () -> Unit, onSources: () -> Unit, padding: PaddingValues) {
    val step by viewModel.step.collectAsStateWithLifecycle()
    RefreshContent(viewModel.name, step, RefreshActions(onBack, viewModel::check, viewModel::choose, viewModel::apply, onNewFile, onSources), padding)
}

/** What changed where a playlist was copied from, and what of it to take over. */
@Composable
fun RefreshContent(name: String, step: RefreshStep, actions: RefreshActions, padding: PaddingValues) =
    LibraryPage(stringResource(R.string.refresh_title), actions.onBack, padding) {
        item(key = "name") { SongText(name, OpenTuneType.Section, Modifier.padding(horizontal = Space.Small, vertical = Space.Small), OpenTuneTheme.colors.text, maxLines = 3) }
        when (step) {
            is RefreshStep.Checking -> item(key = "checking") {
                val words = if (step.read == 0) stringResource(R.string.refresh_checking) else pluralStringResource(R.plurals.refresh_read, step.read, step.read)
                Column(Modifier.padding(horizontal = Space.Small)) { Detail(words, inset = false) }
            }
            is RefreshStep.Cannot -> item(key = "cannot") { Cannot(step.why, actions) }
            is RefreshStep.Found -> found(step, actions)
            RefreshStep.Done -> item(key = "done") {
                LibraryNotice(stringResource(R.string.refresh_done), stringResource(R.string.refresh_done_detail), Modifier.padding(top = Space.Large), stringResource(R.string.refresh_back), actions.onBack)
            }
        }
    }

private fun LazyListScope.found(step: RefreshStep.Found, actions: RefreshActions) {
    val changes = step.changes
    val choice = step.choice
    if (changes.isEmpty) {
        item(key = "same") {
            LibraryNotice(stringResource(R.string.refresh_same), stringResource(R.string.refresh_same_detail, changes.source), Modifier.padding(top = Space.Large), stringResource(R.string.refresh_back), actions.onBack)
        }
    } else {
        item(key = "about") { Column(Modifier.padding(horizontal = Space.Small)) { Detail(stringResource(R.string.refresh_about, changes.source), inset = false) } }
        item(key = "choices") { Choices(changes, choice, actions.onChoose) }
        item(key = "apply") {
            Buttons(Modifier.padding(top = Space.Medium)) {
                when {
                    step.applying -> Text(stringResource(R.string.refresh_applying), style = OpenTuneType.Body, color = OpenTuneTheme.colors.textSecondary)
                    step.changesSomething -> MainButton(stringResource(R.string.refresh_apply), actions.onApply)
                }
                if (!step.applying) ChipButton(stringResource(R.string.refresh_leave), actions.onBack)
            }
        }
        if (step.failed) item(key = "failed") {
            Text(
                stringResource(R.string.refresh_failed),
                style = OpenTuneType.Body,
                color = OpenTuneTheme.colors.error,
                modifier = Modifier.padding(horizontal = Space.Small).semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
    }
    item(key = "stays") { Stays(changes) }
    songs("added", changes.added, R.string.refresh_added_title, changes.addedCount)
    songs("gone", changes.gone, R.string.refresh_gone_title, changes.goneCount)
}

@Composable
private fun Choices(changes: PlaylistChanges, choice: PlaylistChoice, onChoose: (PlaylistChoice) -> Unit) = Column(Modifier.padding(horizontal = Space.Small)) {
    if (changes.addedCount > 0) {
        SwitchRow(
            pluralStringResource(R.plurals.refresh_add, changes.addedCount, changes.addedCount),
            stringResource(R.string.refresh_add_detail),
            choice.add,
            { onChoose(choice.copy(add = it)) },
        )
    }
    if (changes.goneCount > 0) {
        SwitchRow(
            pluralStringResource(R.plurals.refresh_remove, changes.goneCount, changes.goneCount),
            stringResource(R.string.refresh_remove_detail, changes.source),
            choice.remove,
            { onChoose(choice.copy(remove = it)) },
        )
    }
    if (changes.reordered) {
        SwitchRow(
            stringResource(R.string.refresh_reorder),
            stringResource(if (changes.ownOrder) R.string.refresh_reorder_own else R.string.refresh_reorder_detail),
            choice.reorder,
            { onChoose(choice.copy(reorder = it)) },
        )
    }
}

/** What is never touched, so nobody has to wonder. */
@Composable
private fun Stays(changes: PlaylistChanges) = Column(
    Modifier.padding(horizontal = Space.Small).padding(top = Space.Medium),
    verticalArrangement = Arrangement.spacedBy(Space.XSmall),
) {
    if (changes.ownSongs > 0) Detail(pluralStringResource(R.plurals.refresh_own, changes.ownSongs, changes.ownSongs), inset = false)
    if (changes.takenOut > 0) Detail(pluralStringResource(R.plurals.refresh_taken_out, changes.takenOut, changes.takenOut), inset = false)
    if (changes.unavailable > 0) Detail(pluralStringResource(R.plurals.refresh_unavailable, changes.unavailable, changes.unavailable, changes.source), inset = false)
    if (changes.cutShort) Detail(stringResource(R.string.refresh_cut_short), inset = false)
}

private fun LazyListScope.songs(key: String, songs: List<LinkTrack>, title: Int, count: Int) {
    if (songs.isEmpty()) return
    item(key = key) { PartTitle(stringResource(title)) }
    itemsIndexed(songs, key = { index, _ -> "$key:$index" }, contentType = { _, _ -> "track" }) { index, song -> TrackRow(song, index, songs.size) }
    val more = count - songs.size
    if (more > 0) item(key = "$key:more") { Column(Modifier.padding(horizontal = Space.Small)) { Detail(pluralStringResource(R.plurals.import_more, more, more)) } }
}

@Composable
private fun Cannot(why: CannotCheck, actions: RefreshActions) {
    val detail = when (why) {
        CannotCheck.NOT_IMPORTED -> R.string.refresh_not_imported
        CannotCheck.NEEDS_NEWER_FILE -> R.string.refresh_needs_file
        CannotCheck.NEW_FILE_WAITS -> R.string.refresh_file_waits
        CannotCheck.NO_SOURCE -> R.string.refresh_no_source
        CannotCheck.NOT_THERE -> R.string.refresh_not_there
        CannotCheck.OFFLINE -> R.string.refresh_offline
        CannotCheck.SOURCE_ERROR -> R.string.refresh_source_error
    }
    val button: Pair<Int, () -> Unit>? = when (why) {
        CannotCheck.NOT_IMPORTED, CannotCheck.NOT_THERE -> null
        CannotCheck.NEEDS_NEWER_FILE -> R.string.refresh_choose_file to actions.onNewFile
        CannotCheck.NEW_FILE_WAITS -> R.string.refresh_open_file to actions.onNewFile
        CannotCheck.NO_SOURCE -> R.string.search_open_settings to actions.onSources
        CannotCheck.OFFLINE, CannotCheck.SOURCE_ERROR -> R.string.search_try_again to actions.onCheck
    }
    LibraryNotice(
        stringResource(R.string.refresh_cannot),
        stringResource(detail),
        Modifier.padding(top = Space.Large),
        action = button?.let { stringResource(it.first) },
        onAction = { button?.second?.invoke() },
    )
}

@Preview
@Composable
private fun FoundPreview() = OpenTuneTheme {
    val changes = PlaylistChanges("1", "YouTube Music", listOf(LinkTrack("Hollow", "Idris", null)), gone = listOf(LinkTrack("Rooms", "Abel", null)), reordered = true, ownSongs = 2)
    RefreshContent("Night Drive", RefreshStep.Found(changes), RefreshActions(), PaddingValues())
}
