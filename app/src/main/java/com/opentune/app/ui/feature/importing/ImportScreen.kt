package com.opentune.app.ui.feature.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.LinkImport
import com.opentune.app.domain.model.LinkProblem
import com.opentune.app.domain.model.LinkSongs
import com.opentune.app.domain.model.LinkStage
import com.opentune.app.domain.model.LinkTask
import com.opentune.app.domain.model.LinkTrack
import com.opentune.app.domain.model.LinkWork
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.feature.library.LibraryFailed
import com.opentune.app.ui.feature.library.LibraryPage
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverWash
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space

@Immutable
class ImportActions(
    val onBack: () -> Unit = {},
    val onOpen: (String) -> Unit = {},
    val onGoOn: (String) -> Unit = {},
    val onSave: (String) -> Unit = {},
    val onDiscard: (String) -> Unit = {},
    val onShow: (String) -> Unit = {},
    val onStartOver: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onPlaylist: (PlaylistId) -> Unit = {},
    /** Settings' music sources, when none that reads links is on. */
    val onSources: () -> Unit = {},
    /** The other way in: Spotify's file. */
    val onRoute: (ImportRoute) -> Unit = {},
)

/** A playlist from its link or from Spotify's file, connected to their view models. */
@Composable
fun ImportScreen(viewModel: ImportViewModel, files: FileImportViewModel, actions: ImportActions, padding: PaddingValues, modifier: Modifier = Modifier) {
    val route by files.route.collectAsStateWithLifecycle()
    if (route == ImportRoute.FILE) return FileImportScreen(files, actions, padding, modifier)
    val step by viewModel.step.collectAsStateWithLifecycle()
    val link by viewModel.link.collectAsStateWithLifecycle()
    val light by viewModel.light.collectAsStateWithLifecycle()
    ImportContent(step, link, actions, padding, modifier, light)
}

/** One page that changes with the step: the link, the playlist it leads to, and what came of it. */
@Composable
fun ImportContent(
    step: ImportStep,
    link: String,
    actions: ImportActions,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    light: CoverLight? = null,
) = CoverWash(light, modifier.fillMaxSize()) {
    LibraryPage(stringResource(R.string.link_title), actions.onBack, padding) {
        when (step) {
            ImportStep.Unknown -> Unit
            ImportStep.Failed -> item(key = "failed") { LibraryFailed(actions.onRetry, Modifier.padding(top = Space.XLarge)) }
            is ImportStep.Link -> askForLink(step, link, actions)
            ImportStep.Opening -> item(key = "opening") { OpeningPlaylist(actions.onStartOver) }
            is ImportStep.Preview -> preview(step.import, step.work, actions)
            is ImportStep.Done -> done(step.import, actions)
        }
    }
}

private fun LazyListScope.askForLink(step: ImportStep.Link, link: String, actions: ImportActions) {
    item(key = "route") { RouteChoice(ImportRoute.LINK, actions.onRoute) }
    item(key = "link") { LinkForm(link, step.problem, actions) }
    if (step.past.isEmpty()) return
    item(key = "past") { PartTitle(stringResource(R.string.link_past)) }
    itemsIndexed(step.past, key = { _, import -> import.id }) { index, import ->
        PastImport(import, index, step.past.size) { actions.onShow(import.id) }
    }
}

private fun LazyListScope.preview(import: LinkImport, work: LinkWork, actions: ImportActions) {
    item(key = "playlist") { PlaylistHead(import) }
    item(key = "progress") { Progress(import, work) }
    item(key = "buttons") { PreviewButtons(import, work, actions) }
    if (import.stage == LinkStage.READY || work.task == null) item(key = "counts") { Counts(import) }
    tracks("first", import.first, R.string.link_first, more = import.songs.read - import.first.size)
    if (import.stage == LinkStage.READY) tracks("missing", import.missing, R.string.link_missing, more = import.songs.unavailable - import.missing.size)
}

private fun LazyListScope.done(import: LinkImport, actions: ImportActions) {
    item(key = "playlist") { PlaylistHead(import) }
    item(key = "result") { Result(import) }
    item(key = "buttons") {
        Buttons {
            import.playlist?.let { MainButton(stringResource(R.string.link_open_playlist), { actions.onPlaylist(it) }) }
            ChipButton(stringResource(R.string.link_another), actions.onStartOver)
        }
    }
    item(key = "counts") { Counts(import) }
    tracks("missing", import.missing, R.string.link_missing, more = import.songs.unavailable - import.missing.size)
    item(key = "forget") { Buttons(Modifier.padding(top = Space.Large)) { ChipButton(stringResource(R.string.link_forget), { actions.onDiscard(import.id) }) } }
}

/** What can be done with a playlist that isn't in the library yet. While it is being saved: nothing, for a moment. */
@Composable
private fun PreviewButtons(import: LinkImport, work: LinkWork, actions: ImportActions) {
    if (work.task == LinkTask.SAVING) return
    val songs = import.songs.available
    Buttons {
        when {
            work.task == LinkTask.READING -> Unit
            import.stage == LinkStage.READY -> if (songs > 0) {
                MainButton(pluralStringResource(R.plurals.link_import, songs, songs), { actions.onSave(import.id) })
            }
            else -> {
                MainButton(
                    stringResource(if (work.problem == null) R.string.import_continue else R.string.search_try_again),
                    { actions.onGoOn(import.id) },
                )
                if (songs > 0) ChipButton(pluralStringResource(R.plurals.link_import_these, songs, songs), { actions.onSave(import.id) })
            }
        }
        ChipButton(stringResource(if (work.task == null && import.stage == LinkStage.READY && songs == 0) R.string.link_another else R.string.dialog_cancel), { actions.onDiscard(import.id) })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Buttons(modifier: Modifier = Modifier, content: @Composable () -> Unit) = FlowRow(
    modifier.fillMaxWidth().padding(horizontal = Space.Small, vertical = Space.Small),
    horizontalArrangement = Arrangement.spacedBy(Space.Small),
    verticalArrangement = Arrangement.spacedBy(Space.Small),
) { content() }

/** Songs to look at, not to play: they aren't in the library yet, or can't be. */
private fun LazyListScope.tracks(key: String, tracks: List<LinkTrack>, title: Int, more: Int) {
    if (tracks.isEmpty()) return
    item(key = key) { PartTitle(stringResource(title)) }
    itemsIndexed(tracks, key = { index, _ -> "$key:$index" }, contentType = { _, _ -> "track" }) { index, track ->
        TrackRow(track, index, tracks.size)
    }
    if (more > 0) item(key = "$key:more") { Column { Detail(pluralStringResource(R.plurals.import_more, more, more), Modifier.padding(top = Space.Small)) } }
}

@Preview
@Composable
private fun PreviewPreview() = OpenTuneTheme {
    val songs = LinkSongs(read = 200, available = 197, unavailable = 2, repeats = 1, told = 200, cutShort = false)
    val import = LinkImport("1", "YouTube Music", "Night Drive", "Mere", null, LinkStage.READY, songs, listOf(LinkTrack("Hollow", "Idris", null)))
    ImportContent(ImportStep.Preview(import), "", ImportActions(), PaddingValues())
}

@Preview
@Composable
private fun LinkPreview() = OpenTuneTheme { ImportContent(ImportStep.Link(LinkProblem.NOT_THERE), "https://", ImportActions(), PaddingValues()) }
