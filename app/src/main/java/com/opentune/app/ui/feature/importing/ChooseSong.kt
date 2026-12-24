package com.opentune.app.ui.feature.importing

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.FileSongState
import com.opentune.app.domain.model.FileTrack
import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.components.formFieldColors
import com.opentune.app.ui.components.inWell
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** The page where the user says which recording an entry of the file is. */
internal fun LazyListScope.choosing(step: FileStep.Choosing, actions: FileImportActions) {
    val track = step.track
    item(key = "wanted") { Wanted(track) }
    recordings("known", track.known, track, step, actions)
    item(key = "search") { SearchByHand(track, step.search, actions) }
    // What is offered above already isn't said twice.
    val found = step.search.songs?.filter { song -> track.known.none { it.ref == song.ref } }.orEmpty()
    recordings("found", found, track, step, actions)
    if (track.picked && track.state != FileSongState.LOCAL) {
        item(key = "leave out") {
            Buttons(Modifier.padding(top = Space.Large)) { ChipButton(stringResource(R.string.file_leave_out), { actions.onLeaveOut(step.import.id, track.position) }) }
        }
    }
}

private val FileTrack.known: List<FoundSong> get() = listOfNotNull(match) + choices

private fun LazyListScope.recordings(key: String, songs: List<FoundSong>, track: FileTrack, step: FileStep.Choosing, actions: FileImportActions) =
    itemsIndexed(songs, key = { _, song -> "$key:${song.ref.providerId.value}/${song.ref.externalId}" }, contentType = { _, _ -> "recording" }) { index, song ->
        Recording(song, song.ref == track.match?.ref, index, songs.size) { actions.onChoose(step.import.id, track.position, song) }
    }

/** The song in Spotify's words. */
@Composable
private fun Wanted(track: FileTrack) {
    val colors = OpenTuneTheme.colors
    Column(
        Modifier.padding(horizontal = Space.Small).padding(top = Space.Large, bottom = Space.Large).widthIn(max = PageWidth),
        verticalArrangement = Arrangement.spacedBy(Space.XSmall),
    ) {
        Text(stringResource(R.string.file_wanted), style = OpenTuneType.Label, color = colors.textSecondary)
        SongText(track.title, OpenTuneType.TopResult, Modifier.semantics { heading() }, colors.text, maxLines = 3)
        listOfNotNull(track.artist, track.album).joinToString(" • ").takeIf { it.isNotEmpty() }?.let {
            SongText(it, OpenTuneType.TopArtist, color = colors.textSecondary, maxLines = 3)
        }
        Text(
            stringResource(
                when (track.state) {
                    FileSongState.CHECK -> R.string.file_why_check
                    FileSongState.MATCHED -> R.string.file_why_matched
                    FileSongState.LOCAL -> R.string.file_why_local
                    else -> R.string.file_why_not_found
                },
            ),
            style = OpenTuneType.Body,
            color = colors.text,
            modifier = Modifier.padding(top = Space.Small),
        )
    }
}

@Composable
private fun Recording(song: FoundSong, chosen: Boolean, index: Int, count: Int, onChoose: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Row(
        Modifier
            .padding(horizontal = Space.Small)
            .inWell(index, count)
            .fillMaxWidth()
            .clip(PictureShape)
            .selectable(chosen, interactionSource = null, indication = RowPress, role = Role.RadioButton, onClick = onChoose)
            .heightIn(min = ControlSize.Row)
            .padding(vertical = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(song.artworkUrl, song.title, Modifier.size(PictureSide).clip(PictureShape).border(1.dp, colors.hairline, PictureShape))
        Column(Modifier.weight(1f)) {
            SongText(song.title, OpenTuneType.Song, color = colors.text, maxLines = 2)
            song.artist?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary) }
            song.line(withTitle = false).takeIf { it.isNotEmpty() }?.let { SongText(it, OpenTuneType.Label, color = colors.textSecondary) }
        }
        if (chosen) Icon(painterResource(R.drawable.ic_check), null, Modifier.padding(end = Space.Small).size(ControlSize.Icon), tint = colors.light)
    }
}

@Composable
private fun SearchByHand(track: FileTrack, search: SongSearch, actions: FileImportActions) {
    val colors = OpenTuneTheme.colors
    val field = rememberTextFieldState(track.words)
    val keyboard = LocalSoftwareKeyboardController.current
    val ask = {
        keyboard?.hide()
        actions.onSearch(field.text.toString())
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.Small, vertical = Space.Large).widthIn(max = PageWidth),
        verticalArrangement = Arrangement.spacedBy(Space.Medium),
    ) {
        OutlinedTextField(
            state = field,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.file_search_field), style = OpenTuneType.Label) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(ControlSize.Icon), tint = colors.textSecondary) },
            textStyle = OpenTuneType.Body,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { ask() },
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = FieldShape,
            colors = formFieldColors(),
        )
        MainButton(stringResource(R.string.file_search), ask)
        val words = when {
            search.running -> R.string.file_searching
            search.problem == ImportStop.NO_SOURCE -> R.string.import_no_source
            search.problem != null -> R.string.file_search_failed
            search.songs?.isEmpty() == true -> R.string.file_search_nothing
            else -> null
        }
        words?.let {
            Text(
                stringResource(it),
                style = OpenTuneType.Body,
                color = if (search.problem != null) colors.error else colors.text,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private val FieldShape = RoundedCornerShape(20.dp)
