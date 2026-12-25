package com.opentune.app.ui.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.CoverOf
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongDownload
import com.opentune.app.domain.model.artistLine
import com.opentune.app.domain.model.cover
import com.opentune.app.ui.components.Anchor
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.SquareMosaic
import com.opentune.app.ui.components.boundsOnScreen
import com.opentune.app.ui.glass.GlassSlab
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** A playlist, or the favourites when it has no [name], that is kept on the phone. */
data class DownloadedList(val owner: DownloadOwner, val name: String?, val covers: List<CoverOf>, val list: ListDownload)

/** What the tiles of downloads lead to. */
class DownloadShelfActions(
    val onAll: () -> Unit,
    val onList: (DownloadOwner) -> Unit,
    val onPlay: (List<Song>, Song) -> Unit,
)

/**
 * The downloads as covers in glass, like the playlists: songs on their way first, each with how far it
 * has come, then the lists that are kept, then the newest songs on the phone.
 */
@Composable
internal fun DownloadShelf(downloads: DownloadsUi, actions: DownloadShelfActions, menu: RowMenuState, modifier: Modifier = Modifier) = LazyRow(
    modifier = modifier,
    contentPadding = PaddingValues(horizontal = Space.Large, vertical = Space.Medium),
    horizontalArrangement = Arrangement.spacedBy(Space.XSmall),
) {
    items(downloads.coming.take(MOST_COMING), key = { "song:${it.song.id.value}" }, contentType = { "coming" }) { download ->
        ComingTile(download, downloads, actions.onAll, menu, Modifier.animateItem())
    }
    lists(downloads.lists, actions.onList)
    items(downloads.done.asReversed().take(MOST_DONE), key = { "song:${it.id.value}" }, contentType = { "song" }) { song ->
        DownloadTile(song.title, song.artistLine, listOf(song.cover()), { actions.onPlay(downloads.done, song) }, Modifier.animateItem(), song, menu)
    }
}

/** Only the lists, for the page that has every song below them. */
@Composable
internal fun DownloadedLists(lists: List<DownloadedList>, onOpen: (DownloadOwner) -> Unit, modifier: Modifier = Modifier) =
    LazyRow(modifier, contentPadding = PaddingValues(vertical = Space.Medium), horizontalArrangement = Arrangement.spacedBy(Space.XSmall)) { lists(lists, onOpen) }

private fun LazyListScope.lists(lists: List<DownloadedList>, onOpen: (DownloadOwner) -> Unit) =
    items(lists, key = { "list:${it.owner}" }, contentType = { "list" }) { kept ->
        val (done, possible) = kept.list.done to kept.list.possible
        DownloadTile(
            name = kept.name ?: stringResource(R.string.library_favourites),
            line = if (done < possible) stringResource(R.string.list_downloading, done, possible) else pluralStringResource(R.plurals.library_songs, done, done),
            covers = kept.covers,
            onClick = { onOpen(kept.owner) },
            modifier = Modifier.animateItem(),
            share = if (done < possible) done.toFloat() / possible else null,
        )
    }

/** Pressing it leads to where everything on its way is listed. */
@Composable
private fun ComingTile(download: SongDownload, downloads: DownloadsUi, onOpen: () -> Unit, menu: RowMenuState, modifier: Modifier) {
    val progress = downloads.progressOf(download)
    DownloadTile(
        name = download.song.title,
        line = progress?.share?.let { stringResource(R.string.download_running_share, (it * 100).toInt()) } ?: download.words(progress, downloads.waitsForWifi),
        covers = listOf(download.song.cover()),
        onClick = onOpen,
        modifier = modifier,
        song = download.song,
        menu = menu,
        share = if (download.state == DownloadState.WAITING) progress?.share ?: 0f else null,
        here = false,
    )
}

/** One cover, or four, in a slab of glass, with its name. Held, a song opens its menu. */
@Composable
private fun DownloadTile(
    name: String,
    line: String?,
    covers: List<CoverOf>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    song: Song? = null,
    menu: RowMenuState? = null,
    share: Float? = null,
    here: Boolean = true,
) {
    val colors = OpenTuneTheme.colors
    val anchor = remember { Anchor() }
    val more = stringResource(R.string.search_more_for, name)
    val openMenu: (() -> Unit)? = if (song != null && menu != null) ({ menu.open(song, anchor.bounds) }) else null
    Column(
        modifier
            .combinedClickable(interactionSource = null, indication = TilePress, role = Role.Button, onLongClick = openMenu, onClick = onClick)
            .semantics(mergeDescendants = true) { if (openMenu != null) customActions = listOf(CustomAccessibilityAction(more) { openMenu(); true }) }
            .onGloballyPositioned { anchor.bounds = it.boundsOnScreen() }
            .padding(Space.Small)
            .width(TileSide),
    ) {
        GlassSlab(Modifier.size(TileSide)) {
            Box(Modifier.fillMaxSize().background(colors.hairline)) {
                // A song that isn't here yet is fainter than those that are.
                SquareMosaic(covers, Modifier.fillMaxSize().alpha(if (here) 1f else 0.6f))
            }
        }
        if (share != null) DownloadRod(share)
        SongText(name, OpenTuneType.Song, Modifier.padding(top = Space.Small), colors.text)
        line?.let { Text(it, style = OpenTuneType.Artist, color = colors.textSecondary, maxLines = 1) }
    }
}

private val TileSide = 140.dp
private const val MOST_COMING = 6
private const val MOST_DONE = 12
private val TilePress = PressIndication(RoundedCornerShape(Corner.Slab + Space.Small), shrinks = true)
