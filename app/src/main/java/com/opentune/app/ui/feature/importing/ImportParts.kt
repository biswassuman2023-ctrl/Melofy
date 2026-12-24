package com.opentune.app.ui.feature.importing

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.LinkImport
import com.opentune.app.domain.model.LinkProblem
import com.opentune.app.domain.model.LinkStage
import com.opentune.app.domain.model.LinkTask
import com.opentune.app.domain.model.LinkTrack
import com.opentune.app.domain.model.LinkWork
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.formFieldColors
import com.opentune.app.ui.components.inWell
import com.opentune.app.ui.glass.GlassSlab
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space
import kotlinx.coroutines.launch

/** The field for a link, a button that fills it from the clipboard, and how to get one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LinkForm(link: String, problem: LinkProblem?, actions: ImportActions) {
    val colors = OpenTuneTheme.colors
    val field = rememberTextFieldState(link)
    // A link shared from another app comes while the page may already be open.
    LaunchedEffect(link) { if (link.isNotEmpty() && field.text.toString() != link) field.setTextAndPlaceCursorAtEnd(link) }
    val keyboard = LocalSoftwareKeyboardController.current
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val open = {
        keyboard?.hide()
        actions.onOpen(field.text.toString())
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.Small).padding(top = Space.Large).widthIn(max = PageWidth),
        verticalArrangement = Arrangement.spacedBy(Space.Medium),
    ) {
        Text(stringResource(R.string.link_heading), style = OpenTuneType.Title, color = colors.text, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.link_about), style = OpenTuneType.Body, color = colors.textSecondary)
        OutlinedTextField(
            state = field,
            modifier = Modifier.fillMaxWidth().padding(top = Space.Small),
            label = { Text(stringResource(R.string.link_field), style = OpenTuneType.Label) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_link), null, Modifier.size(ControlSize.Icon), tint = colors.textSecondary) },
            textStyle = OpenTuneType.Body,
            isError = problem != null,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Uri, ImeAction.Go),
            onKeyboardAction = { open() },
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = FieldShape,
            colors = formFieldColors(),
        )
        problem?.let {
            Text(
                stringResource(it.words),
                style = OpenTuneType.Body,
                color = colors.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.Small), verticalArrangement = Arrangement.spacedBy(Space.Small)) {
            MainButton(stringResource(R.string.link_find), open)
            ChipButton(
                stringResource(R.string.link_paste),
                {
                    scope.launch {
                        val clip = clipboard.getClipEntry()?.clipData
                        if (clip != null && clip.itemCount > 0) field.setTextAndPlaceCursorAtEnd(clip.getItemAt(0).coerceToText(context).toString().trim())
                    }
                },
            )
            if (problem == LinkProblem.NO_SOURCE) ChipButton(stringResource(R.string.search_open_settings), actions.onSources)
        }
        Column(Modifier.padding(top = Space.Large), verticalArrangement = Arrangement.spacedBy(Space.Small)) {
            Text(stringResource(R.string.link_how), style = OpenTuneType.Section, color = colors.text, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.link_how_share), style = OpenTuneType.Body, color = colors.textSecondary)
            Text(stringResource(R.string.link_how_public), style = OpenTuneType.Body, color = colors.textSecondary)
        }
    }
}

/** The shape of what is coming, while the first page is on its way. */
@Composable
internal fun OpeningPlaylist(onCancel: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val label = stringResource(R.string.link_opening)
    Column(Modifier.padding(horizontal = Space.Small).padding(top = Space.Large), verticalArrangement = Arrangement.spacedBy(Space.Large)) {
        Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(Space.Large), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.size(CoverSide).clip(CoverShape).background(colors.hairline))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.Small)) {
                Box(Modifier.fillMaxWidth(LINE).height(28.dp).clip(LineShape).background(colors.hairline))
                Box(Modifier.fillMaxWidth(SHORT_LINE).height(16.dp).clip(LineShape).background(colors.hairline))
            }
        }
        Text(label, style = OpenTuneType.Body, color = colors.text, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        ChipButton(stringResource(R.string.dialog_cancel), onCancel)
    }
}

/** The playlist's own picture in glass, its name, who made it and where it is from. */
@Composable
internal fun PlaylistHead(import: LinkImport) = PlaylistHead(import.name, import.artworkUrl, import.owner, import.source)

@Composable
internal fun PlaylistHead(name: String, artworkUrl: String?, owner: String?, source: String) {
    val colors = OpenTuneTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.Small).padding(top = Space.Large, bottom = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Large),
        verticalAlignment = Alignment.Bottom,
    ) {
        GlassSlab(Modifier.size(CoverSide)) { Artwork(artworkUrl, name, Modifier.fillMaxSize()) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.XSmall)) {
            SongText(name, OpenTuneType.TopResult, Modifier.semantics { heading() }, colors.text, maxLines = 4)
            owner?.takeIf { it != source }?.let { SongText(it, OpenTuneType.TopArtist, color = colors.textSecondary, maxLines = 2) }
            Text(source, style = OpenTuneType.Label, color = colors.textSecondary)
        }
    }
}

/** How far the reading or saving is, or why it stopped. Nothing once the playlist is ready. */
@Composable
internal fun Progress(import: LinkImport, work: LinkWork) {
    val colors = OpenTuneTheme.colors
    val songs = import.songs
    val saving = work.task == LinkTask.SAVING
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.Small, vertical = Space.Small).widthIn(max = PageWidth),
        verticalArrangement = Arrangement.spacedBy(Space.Small),
    ) {
        if (work.task != null) {
            val done = if (saving) work.saved else songs.read
            val all = if (saving) songs.available else songs.total
            ProgressLine(done, all)
            // Every page changes these numbers; TalkBack asks the line above for them instead of hearing each.
            Text(
                stringResource(if (saving) R.string.link_saving else R.string.link_reading, done, all),
                style = OpenTuneType.Song,
                color = colors.text,
            )
            if (!saving) Detail(stringResource(R.string.link_leave), inset = false)
            return@Column
        }
        work.problem?.let {
            Text(
                stringResource(it.words),
                style = OpenTuneType.Body,
                color = colors.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        when {
            import.stage == LinkStage.READING -> Text(stringResource(R.string.link_partly, songs.read, songs.total), style = OpenTuneType.Body, color = colors.text)
            songs.read == 0 -> Text(stringResource(R.string.link_empty), style = OpenTuneType.Body, color = colors.text)
            songs.available == 0 -> Text(stringResource(R.string.link_none_available, import.source), style = OpenTuneType.Body, color = colors.text)
        }
        if (import.stage == LinkStage.READY && songs.cutShort) Detail(stringResource(R.string.link_too_long, LinkImport.MOST_SONGS), inset = false)
        import.earlier?.let { SongText(stringResource(R.string.link_earlier, it), OpenTuneType.Body, color = colors.text, maxLines = 4) }
    }
}

@Composable
internal fun ProgressLine(done: Int, all: Int) {
    val colors = OpenTuneTheme.colors
    val part = if (all > 0) (done.toFloat() / all).coerceIn(0f, 1f) else 0f
    val shown by animateFloatAsState(part, Motion.fade(Motion.SHEET_OPEN, OpenTuneTheme.effects), label = "import")
    val label = stringResource(R.string.link_progress)
    Box(
        Modifier
            .fillMaxWidth()
            .height(LineHeight)
            .clip(CircleShape)
            .background(colors.hairline)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(done.toFloat(), 0f..maxOf(all, 1).toFloat())
            }
            .drawBehind {
                val width = size.width * shown
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRoundRect(colors.light, Offset(left, 0f), Size(width, size.height), CornerRadius(size.height / 2))
            },
    )
}

/** What became of the playlist, said once when it appears. */
@Composable
internal fun Result(import: LinkImport) {
    val colors = OpenTuneTheme.colors
    val songs = import.songs
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.Small, vertical = Space.Small).widthIn(max = PageWidth).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(Space.XSmall),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.Small), verticalAlignment = Alignment.CenterVertically) {
            if (import.playlist != null) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(ControlSize.Icon), tint = colors.light)
            Text(
                stringResource(if (import.playlist == null) R.string.link_deleted else R.string.link_done),
                style = OpenTuneType.Section,
                color = colors.text,
            )
        }
        Text(
            when {
                import.playlist == null -> stringResource(R.string.link_deleted_detail)
                songs.cutShort -> stringResource(R.string.link_done_partly, songs.available, songs.total)
                else -> stringResource(R.string.link_done_detail)
            },
            style = OpenTuneType.Body,
            color = colors.textSecondary,
        )
    }
}

/** What the playlist holds, in numbers. A line that would say nothing isn't there. */
@Composable
internal fun Counts(import: LinkImport) {
    val songs = import.songs
    if (songs.read == 0) return
    val lines = listOfNotNull(
        Count(R.string.link_count_total, songs.total),
        Count(if (import.stage == LinkStage.DONE) R.string.link_count_added else R.string.link_count_available, songs.available),
        Count(R.string.link_count_unavailable, songs.unavailable, stringResource(R.string.link_count_unavailable_detail, import.source)).takeIf { songs.unavailable > 0 },
        Count(R.string.link_count_hidden, songs.hidden, stringResource(R.string.link_count_hidden_detail, import.source)).takeIf { songs.hidden > 0 },
        Count(R.string.link_count_repeats, songs.repeats, stringResource(R.string.link_count_repeats_detail)).takeIf { songs.repeats > 0 },
        Count(R.string.link_count_unread, songs.total - songs.read).takeIf { songs.cutShort && songs.total > songs.read },
    )
    CountLines(lines)
}

@Composable
internal fun CountLines(lines: List<Count>) {
    Column(Modifier.padding(horizontal = Space.Small).padding(top = Space.Small)) {
        lines.forEachIndexed { index, line -> CountRow(line, index, lines.size) }
    }
}

internal class Count(@param:StringRes val label: Int, val number: Int, val detail: String? = null)

@Composable
private fun CountRow(count: Count, index: Int, all: Int) {
    val colors = OpenTuneTheme.colors
    Row(
        Modifier.fillMaxWidth().inWell(index, all).semantics(mergeDescendants = true) { }.heightIn(min = ControlSize.Touch).padding(vertical = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(count.label), style = OpenTuneType.Song, color = colors.text)
            count.detail?.let { Text(it, style = OpenTuneType.Artist, color = colors.textSecondary) }
        }
        Text("%,d".format(count.number), style = OpenTuneType.Section, color = colors.text, modifier = Modifier.padding(end = Space.Small))
    }
}

@Composable
internal fun PartTitle(text: String) = Text(
    text,
    style = OpenTuneType.Section,
    color = OpenTuneTheme.colors.text,
    modifier = Modifier.padding(horizontal = Space.Small).padding(top = PartGap, bottom = Space.Medium).semantics { heading() },
)

@Composable
internal fun Detail(text: String, modifier: Modifier = Modifier, inset: Boolean = true) = Text(
    text,
    style = OpenTuneType.Artist,
    color = OpenTuneTheme.colors.textSecondary,
    modifier = modifier.padding(horizontal = if (inset) Space.Small else 0.dp),
)

@Composable
internal fun TrackRow(track: LinkTrack, index: Int, count: Int) = PictureRow(track.artworkUrl, track.title, track.artist, Modifier.padding(horizontal = Space.Small).inWell(index, count))

/** A playlist brought before; pressing it shows what came of it. */
@Composable
internal fun PastImport(import: LinkImport, index: Int, count: Int, onShow: () -> Unit) {
    val songs = pluralStringResource(R.plurals.library_songs, import.songs.available, import.songs.available)
    val missing = import.songs.unavailable
    PictureRow(
        import.artworkUrl,
        import.name,
        if (missing == 0) songs else pluralStringResource(R.plurals.link_past_missing, missing, songs, missing),
        Modifier.padding(horizontal = Space.Small).inWell(index, count).clickable(interactionSource = null, indication = RowPress, role = Role.Button, onClick = onShow),
        opens = true,
    )
}

@Composable
internal fun PictureRow(pictureUrl: String?, title: String, line: String?, modifier: Modifier, opens: Boolean = false) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.heightIn(min = ControlSize.Row),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(pictureUrl, title, Modifier.size(PictureSide).clip(PictureShape).border(1.dp, colors.hairline, PictureShape))
        Column(Modifier.weight(1f)) {
            SongText(title, OpenTuneType.Song, color = colors.text)
            line?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary) }
        }
        if (opens) Icon(painterResource(R.drawable.ic_forward), null, Modifier.padding(end = Space.Small).size(ControlSize.Icon), tint = colors.textSecondary)
    }
}

internal val LinkProblem.words: Int
    @StringRes get() = when (this) {
        LinkProblem.NOT_A_LINK -> R.string.link_problem_not_a_link
        LinkProblem.OTHER_SITE -> R.string.link_problem_other_site
        LinkProblem.NOT_A_PLAYLIST -> R.string.link_problem_not_a_playlist
        LinkProblem.MIX -> R.string.link_problem_mix
        LinkProblem.PERSONAL -> R.string.link_problem_personal
        LinkProblem.NO_SOURCE -> R.string.link_problem_no_source
        LinkProblem.NOT_THERE -> R.string.link_problem_not_there
        LinkProblem.OFFLINE -> R.string.link_problem_offline
        LinkProblem.SOURCE_ERROR -> R.string.link_problem_source
        LinkProblem.NOT_SAVED -> R.string.link_problem_not_saved
    }

internal val PageWidth = 520.dp
private val PartGap = 28.dp
private val CoverSide = 148.dp
private val CoverShape = RoundedCornerShape(Corner.Slab)
private val FieldShape = RoundedCornerShape(20.dp)
private val LineShape = RoundedCornerShape(8.dp)
private val LineHeight = 6.dp
internal val PictureSide = 52.dp
internal val PictureShape = RoundedCornerShape(Corner.Thumb)
internal val RowPress = PressIndication(PictureShape)
private const val LINE = 0.9f
private const val SHORT_LINE = 0.5f
