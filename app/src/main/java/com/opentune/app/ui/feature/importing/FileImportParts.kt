package com.opentune.app.ui.feature.importing

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.FileFilter
import com.opentune.app.domain.model.FileImport
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.FileReading
import com.opentune.app.domain.model.FileSongState
import com.opentune.app.domain.model.FileSongs
import com.opentune.app.domain.model.FileStage
import com.opentune.app.domain.model.FileTask
import com.opentune.app.domain.model.FileTrack
import com.opentune.app.domain.model.FileWork
import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.components.inWell
import com.opentune.app.ui.components.songLength
import com.opentune.app.ui.feature.settings.ChoiceTrack
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** The two ways a playlist can come in. */
@Composable
internal fun RouteChoice(chosen: ImportRoute, onRoute: (ImportRoute) -> Unit) = ChoiceTrack(
    ImportRoute.entries,
    chosen,
    { stringResource(if (it == ImportRoute.LINK) R.string.import_route_link else R.string.import_route_file) },
    onRoute,
    Modifier.padding(horizontal = Space.Small).padding(top = Space.Large).widthIn(max = PageWidth),
)

@Composable
internal fun FileForm(step: FileStep.Files, actions: FileImportActions) {
    val colors = OpenTuneTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.Small).padding(top = Space.Large).widthIn(max = PageWidth),
        verticalArrangement = Arrangement.spacedBy(Space.Medium),
    ) {
        Text(stringResource(R.string.file_heading), style = OpenTuneType.Title, color = colors.text, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.file_about), style = OpenTuneType.Body, color = colors.textSecondary)
        if (step.reading) {
            Said(stringResource(R.string.file_reading))
        } else {
            step.told?.words()?.let { Said(it, failed = step.told.outcome != FileOutcome.DONE) }
            MainButton(stringResource(R.string.file_choose), actions.onChooseFile)
        }
    }
}

@Composable
private fun FileReading.words(): String? = when {
    outcome == FileOutcome.UNREADABLE -> stringResource(R.string.file_unreadable)
    outcome != FileOutcome.DONE -> stringResource(R.string.file_wrong)
    skipped > 0 -> pluralStringResource(R.plurals.file_skipped, skipped, skipped)
    else -> null
}

/** Something that has just come about; TalkBack hears it. */
@Composable
private fun Said(text: String, failed: Boolean = false) = Text(
    text,
    style = OpenTuneType.Body,
    color = if (failed) OpenTuneTheme.colors.error else OpenTuneTheme.colors.text,
    modifier = Modifier.semantics { liveRegion = if (failed) LiveRegionMode.Assertive else LiveRegionMode.Polite },
)

@Composable
internal fun HowToGetIt() {
    val colors = OpenTuneTheme.colors
    Column(
        Modifier.padding(horizontal = Space.Small).padding(top = Space.XXLarge).widthIn(max = PageWidth),
        verticalArrangement = Arrangement.spacedBy(Space.Small),
    ) {
        Text(stringResource(R.string.file_how), style = OpenTuneType.Section, color = colors.text, modifier = Modifier.semantics { heading() })
        listOf(R.string.file_how_ask, R.string.file_how_zip, R.string.file_how_account).forEach {
            Text(stringResource(it), style = OpenTuneType.Body, color = colors.textSecondary)
        }
    }
}

/** A playlist of the file, or one imported before. */
@Composable
internal fun FileImportRow(import: FileImport, index: Int, count: Int, onOpen: () -> Unit) {
    val songs = import.songs
    val line = when (import.stage) {
        FileStage.READ -> pluralStringResource(R.plurals.library_songs, songs.wanted + songs.leftOut, songs.wanted + songs.leftOut)
        FileStage.LOOKING -> stringResource(R.string.file_looked, songs.looked, songs.wanted)
        FileStage.DONE -> {
            val added = pluralStringResource(R.plurals.library_songs, songs.added, songs.added)
            if (songs.missing == 0) added else stringResource(R.string.file_past_missing, added, songs.missing)
        }
    }
    PictureRow(
        import.artworkUrl,
        import.name,
        line,
        Modifier.padding(horizontal = Space.Small).inWell(index, count).clickable(interactionSource = null, indication = RowPress, role = Role.Button, onClick = onOpen),
        opens = true,
    )
}

/** How far the search or the saving is, or why it stopped. */
@Composable
internal fun FileProgress(import: FileImport, work: FileWork, actions: FileImportActions) {
    val colors = OpenTuneTheme.colors
    val songs = import.songs
    val here = work.import == import.id
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.Small, vertical = Space.Small).widthIn(max = PageWidth),
        verticalArrangement = Arrangement.spacedBy(Space.Small),
    ) {
        when {
            here && work.task == FileTask.SAVING -> Said(stringResource(R.string.file_saving))
            here && work.task == FileTask.LOOKING -> {
                ProgressLine(songs.looked, songs.wanted)
                Text(stringResource(R.string.file_looking, songs.looked, songs.wanted), style = OpenTuneType.Song, color = colors.text)
                Detail(stringResource(R.string.file_leave), inset = false)
            }
            else -> {
                work.problem?.takeIf { here }?.let { Said(stringResource(it.words), failed = true) }
                when {
                    songs.wanted + songs.leftOut + songs.local == 0 -> Text(stringResource(R.string.file_no_songs), style = OpenTuneType.Body, color = colors.text)
                    import.stage == FileStage.READ -> Text(stringResource(R.string.file_ready_to_look), style = OpenTuneType.Body, color = colors.text)
                    songs.waiting > 0 -> Text(stringResource(R.string.file_partly, songs.looked, songs.wanted), style = OpenTuneType.Body, color = colors.text)
                    songs.toCheck > 0 -> Text(pluralStringResource(R.plurals.file_to_check, songs.toCheck, songs.toCheck), style = OpenTuneType.Body, color = colors.text)
                }
                import.earlier?.let { SongText(stringResource(R.string.link_earlier, it), OpenTuneType.Body, color = colors.text, maxLines = 4) }
                if (here && work.problem == ImportStop.NO_SOURCE) ChipButton(stringResource(R.string.search_open_settings), actions.onSources)
            }
        }
    }
}

/** What can be done with the playlist now. While it is being saved: nothing, for a moment. */
@Composable
internal fun FileButtons(step: FileStep.Playlist, actions: FileImportActions) {
    val import = step.import
    val songs = import.songs
    if (step.work.isSaving(import)) return
    val looking = step.work.task == FileTask.LOOKING && step.work.import == import.id
    Buttons {
        when {
            looking -> ChipButton(stringResource(R.string.file_pause), actions.onPause)
            songs.waiting > 0 -> {
                MainButton(
                    when {
                        import.stage == FileStage.READ -> pluralStringResource(R.plurals.file_find, songs.waiting, songs.waiting)
                        step.work.problem != null -> stringResource(R.string.search_try_again)
                        else -> stringResource(R.string.import_continue)
                    },
                    { actions.onLook(import.id) },
                )
                if (songs.ready > 0) ChipButton(pluralStringResource(R.plurals.link_import_these, songs.ready, songs.ready), { actions.onSave(import.id) })
            }
            songs.ready > 0 -> MainButton(pluralStringResource(R.plurals.link_import, songs.ready, songs.ready), { actions.onSave(import.id) })
        }
        if (!looking && songs.waiting == 0 && songs.notFound > 0) ChipButton(stringResource(R.string.import_look_again), { actions.onLookAgain(import.id) })
        if (!looking) ChipButton(stringResource(R.string.file_discard), { actions.onDiscard(import.id) })
    }
}

/** What the playlist holds, in numbers. A line that would say nothing isn't there. */
@Composable
internal fun FileCounts(import: FileImport) {
    val songs = import.songs
    val asked = import.stage != FileStage.READ
    CountLines(
        listOfNotNull(
            Count(R.string.file_count_total, songs.total),
            Count(R.string.link_count_added, songs.added).takeIf { import.stage == FileStage.DONE },
            Count(R.string.file_count_matched, songs.matched).takeIf { asked && import.stage != FileStage.DONE },
            Count(R.string.file_count_check, songs.toCheck, stringResource(R.string.file_count_check_detail)).takeIf { songs.toCheck > 0 },
            Count(R.string.file_count_not_found, songs.notFound, stringResource(R.string.file_count_not_found_detail)).takeIf { songs.notFound > 0 },
            Count(R.string.file_count_waiting, songs.waiting).takeIf { asked && songs.waiting > 0 },
            Count(R.string.file_count_left_out, songs.leftOut).takeIf { songs.leftOut > 0 },
            Count(R.string.link_count_repeats, songs.repeats + songs.sameRecording, stringResource(R.string.link_count_repeats_detail)).takeIf { songs.repeats + songs.sameRecording > 0 },
            Count(R.string.file_count_local, songs.local, stringResource(if (import.stage == FileStage.DONE) R.string.file_count_local_done else R.string.file_count_local_detail)).takeIf { songs.local > 0 },
            Count(R.string.file_count_episodes, songs.episodes, stringResource(R.string.file_count_episodes_detail)).takeIf { songs.episodes > 0 },
            Count(R.string.file_count_unnamed, songs.unnamed, stringResource(R.string.file_count_unnamed_detail)).takeIf { songs.unnamed > 0 },
        ),
    )
}

/** The list's heading, and which of its songs to show. */
@Composable
internal fun FileFilters(step: FileStep.Playlist, actions: FileImportActions) {
    val import = step.import
    val songs = import.songs
    val missing = songs.notFound + songs.local
    PartTitle(stringResource(R.string.file_songs))
    if (step.work.isSaving(import)) return
    Buttons(Modifier.padding(bottom = Space.Small)) {
        if (import.stage == FileStage.LOOKING && (songs.toCheck > 0 || missing > 0 || step.filter != FileFilter.ALL)) {
            Filter(stringResource(R.string.file_filter_all), FileFilter.ALL, step.filter, actions)
            if (songs.toCheck > 0 || step.filter == FileFilter.CHECK) Filter(stringResource(R.string.file_filter_check, songs.toCheck), FileFilter.CHECK, step.filter, actions)
            if (missing > 0 || step.filter == FileFilter.NOT_FOUND) Filter(stringResource(R.string.file_filter_not_found, missing), FileFilter.NOT_FOUND, step.filter, actions)
        }
        if (step.filter == FileFilter.ALL && songs.wanted + songs.leftOut > 1) {
            if (songs.leftOut > 0) ChipButton(stringResource(R.string.file_pick_all), { actions.onPickAll(import.id, true) })
            else ChipButton(stringResource(R.string.file_pick_none), { actions.onPickAll(import.id, false) })
        }
    }
}

@Composable
private fun Filter(label: String, filter: FileFilter, chosen: FileFilter, actions: FileImportActions) = ChipButton(
    label,
    { actions.onFilter(filter) },
    Modifier.semantics { selected = filter == chosen },
    icon = R.drawable.ic_check.takeIf { filter == chosen },
)

/** One entry of the file: Spotify's words, and what they lead to here. Without [actions] it is only to read. */
@Composable
internal fun FileTrackRow(track: FileTrack, index: Int, count: Int, stage: FileStage, actions: FileImportActions?, import: String) {
    val colors = OpenTuneTheme.colors
    // Before the search only the user's own files, which it passes over.
    val canChange = actions != null && track.state.canBeChosen && track.state != FileSongState.WAITING
    val faint = !track.picked || !track.state.canBeChosen && track.state != FileSongState.ADDED
    val title = track.title.ifBlank { stringResource(R.string.file_unnamed) }
    Row(
        Modifier.padding(horizontal = Space.Small).inWell(index, count).fillMaxWidth().heightIn(min = ControlSize.Row),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val change = if (!canChange) Modifier else Modifier.clip(PictureShape).clickable(
            interactionSource = null,
            indication = RowPress,
            onClickLabel = stringResource(R.string.file_choose_title),
            role = Role.Button,
        ) { actions.onChange(track) }
        Row(
            Modifier.weight(1f).then(change).semantics(mergeDescendants = true) { }.heightIn(min = ControlSize.Row).padding(vertical = Space.Small),
            horizontalArrangement = Arrangement.spacedBy(Space.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (stage != FileStage.READ) Cover(track.match?.artworkUrl, title)
            Column(Modifier.weight(1f)) {
                SongText(title, OpenTuneType.Song, color = if (faint) colors.textSecondary else colors.text)
                track.artist?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary) }
                TrackState(track, stage)
            }
        }
        if (actions != null && track.state in PICKABLE) {
            val label = stringResource(R.string.file_include, title)
            Checkbox(
                track.picked,
                { actions.onPick(import, track.position, it) },
                Modifier.semantics { contentDescription = label },
                colors = CheckboxDefaults.colors(checkedColor = colors.action, checkmarkColor = colors.onAction, uncheckedColor = colors.solidEdge),
            )
        }
    }
}

@Composable
private fun Cover(url: String?, name: String) =
    Artwork(url, name, Modifier.size(PictureSide).clip(PictureShape).border(1.dp, OpenTuneTheme.colors.hairline, PictureShape))

/** What the entry leads to, under its name. */
@Composable
private fun TrackState(track: FileTrack, stage: FileStage) {
    val colors = OpenTuneTheme.colors
    val match = track.match
    if (track.state == FileSongState.MATCHED && match != null && track.picked) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.XSmall), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_check), stringResource(R.string.file_count_matched), Modifier.size(StateIcon), tint = colors.light)
            SongText(match.line(withTitle = true), OpenTuneType.Label, color = colors.textSecondary)
        }
        return
    }
    val words = when {
        !track.picked -> stringResource(R.string.file_state_left_out)
        track.state == FileSongState.CHECK -> pluralStringResource(R.plurals.file_state_check, track.choices.size, track.choices.size)
        track.state == FileSongState.WAITING -> stringResource(R.string.file_state_waiting).takeIf { stage != FileStage.READ }
        else -> track.state.words?.let { stringResource(it) }
    } ?: return
    val urgent = track.picked && track.state == FileSongState.CHECK
    Text(words, style = OpenTuneType.Label, color = if (urgent) colors.warning else colors.textSecondary)
}

private val FileSongState.words: Int?
    get() = when (this) {
        FileSongState.NOT_FOUND -> R.string.file_state_not_found
        FileSongState.LOCAL -> R.string.file_state_local
        FileSongState.EPISODE -> R.string.file_state_episode
        FileSongState.UNNAMED -> R.string.file_state_unnamed
        FileSongState.REPEAT -> R.string.file_state_repeat
        else -> null
    }

/** "Hollow • Rooms • 3:20 • Explicit", as far as the source says. */
@Composable
internal fun FoundSong.line(withTitle: Boolean): String = listOfNotNull(
    title.takeIf { withTitle },
    album,
    duration.songLength(),
    stringResource(R.string.file_explicit).takeIf { explicit },
).joinToString(" • ")

@Composable
internal fun FileResult(import: FileImport) {
    val colors = OpenTuneTheme.colors
    val deleted = import.playlist == null
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.Small, vertical = Space.Small).widthIn(max = PageWidth).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(Space.XSmall),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.Small), verticalAlignment = Alignment.CenterVertically) {
            if (!deleted) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(ControlSize.Icon), tint = colors.light)
            Text(stringResource(if (deleted) R.string.link_deleted else R.string.link_done), style = OpenTuneType.Section, color = colors.text)
        }
        Text(stringResource(if (deleted) R.string.file_deleted_detail else R.string.file_done_detail), style = OpenTuneType.Body, color = colors.textSecondary)
    }
}

/** Entries that were named but aren't in the playlist. */
internal val FileSongs.missing: Int get() = waiting + matched + toCheck + notFound + leftOut + local + episodes + unnamed

internal fun FileSongs.under(filter: FileFilter): Int = when (filter) {
    FileFilter.ALL -> total
    FileFilter.CHECK -> toCheck
    FileFilter.NOT_FOUND -> notFound + local
    FileFilter.NOT_ADDED -> missing
}

internal val ImportStop.words: Int
    get() = when (this) {
        ImportStop.NO_ANSWER -> R.string.import_no_answer
        ImportStop.NO_SOURCE -> R.string.import_no_source
        ImportStop.NOT_SAVED -> R.string.import_not_saved
    }

private val PICKABLE = setOf(FileSongState.WAITING, FileSongState.MATCHED, FileSongState.CHECK, FileSongState.NOT_FOUND)
private val StateIcon = 16.dp
