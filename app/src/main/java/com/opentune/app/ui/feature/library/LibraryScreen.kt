package com.opentune.app.ui.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.UserPlaylist
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.CoverMosaic
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.SquareMosaic
import com.opentune.app.ui.components.fadingUnder
import com.opentune.app.ui.glass.GlassSlab
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** Where the Library leads, and what it can do itself. */
@Immutable
class LibraryScreenActions(
    val onFavourites: () -> Unit,
    val onPlaylist: (PlaylistId) -> Unit,
    val onRecentlyPlayed: () -> Unit,
    val onDownloads: () -> Unit,
    val onFindSong: () -> Unit,
    val onCreatePlaylist: (String) -> Unit,
    val onImportPlaylist: () -> Unit,
    /** The music on the user's own server. */
    val onServer: () -> Unit = {},
    val onPlayNow: (Song) -> Unit,
    val onDownloadedList: (DownloadOwner) -> Unit = { onDownloads() },
    /** A song on the phone, with the others there after it. */
    val onPlayDownload: (List<Song>, Song) -> Unit = { _, song -> onPlayNow(song) },
    val songs: SongListActions,
)

/** The Library, connected to its view model. */
@Composable
fun LibraryScreen(viewModel: LibraryViewModel, actions: LibraryScreenActions, padding: PaddingValues, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    LibraryContent(ui, actions, viewModel::retry, padding, modifier)
}

/**
 * The favourites as one large picture, then the playlists, then the last songs played. A part with
 * nothing in it isn't there; with nothing at all, one sentence and the way to Search.
 */
@Composable
fun LibraryContent(
    ui: Loaded<LibraryOverview>,
    actions: LibraryScreenActions,
    onRetry: () -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val direction = LocalLayoutDirection.current
    val menu = rememberRowMenu()
    var naming by rememberSaveable { mutableStateOf(false) }
    val top = padding.calculateTopPadding()
    LazyColumn(
        modifier = modifier.fillMaxSize().fadingUnder(top, top + Space.Small, padding.calculateBottomPadding()),
        contentPadding = PaddingValues(
            start = padding.calculateStartPadding(direction),
            top = top + Space.Large,
            end = padding.calculateEndPadding(direction),
            bottom = padding.calculateBottomPadding(),
        ),
    ) {
        item(key = "title") {
            Text(
                stringResource(R.string.destination_library),
                style = OpenTuneType.Hero,
                color = OpenTuneTheme.colors.text,
                modifier = Modifier.padding(horizontal = Space.ScreenEdge).semantics { heading() },
            )
        }
        when (ui) {
            Loaded.Loading -> item(key = "loading") { LibraryLoading() }
            Loaded.Failed -> item(key = "failed") { LibraryFailed(onRetry, Modifier.padding(horizontal = Space.Large, vertical = Space.Huge)) }
            is Loaded.Ready -> if (ui.value.isEmpty) {
                item(key = "empty") { EmptyLibrary(actions.onFindSong, actions.onImportPlaylist) { naming = true } }
                ui.value.server?.let { item(key = "server") { ServerLink(it, actions.onServer) } }
            } else {
                overview(ui.value, actions, menu) { naming = true }
            }
        }
    }
    RowMenu(menu, actions.songs)
    if (naming) NewPlaylistDialog(actions.onCreatePlaylist) { naming = false }
}

private fun LazyListScope.overview(library: LibraryOverview, actions: LibraryScreenActions, menu: RowMenuState, onNewPlaylist: () -> Unit) {
    if (library.favourites > 0) {
        item(key = "favourites") { Favourites(library, actions.onFavourites) }
    }
    downloads(library.downloads, actions, menu)
    item(key = "playlists") { Playlists(library.playlists, actions.onPlaylist, actions.onImportPlaylist, onNewPlaylist) }
    library.server?.let { item(key = "server") { ServerLink(it, actions.onServer) } }
    if (library.recent.isNotEmpty()) {
        item(key = "recent") {
            SectionLink(stringResource(R.string.library_recently_played), detail = null, actions.onRecentlyPlayed, Modifier.padding(top = SectionGap))
        }
        itemsIndexed(library.recent, key = { _, song -> "recent:${song.id.value}" }, contentType = { _, _ -> "song" }) { index, song ->
            LibrarySongRow(
                song = song,
                index = index,
                count = library.recent.size,
                menu = menu,
                onPlay = { actions.onPlayNow(song) },
                modifier = Modifier.padding(horizontal = Space.Large),
            )
        }
    }
}

/** What is on the phone and on its way, as covers. Its name leads to all of it. */
private fun LazyListScope.downloads(downloads: DownloadsUi, actions: LibraryScreenActions, menu: RowMenuState) {
    if (downloads.isEmpty) return
    item(key = "downloads") {
        Column(Modifier.padding(top = SectionGap)) {
            SectionLink(stringResource(R.string.downloads_title), downloads.summary(), actions.onDownloads)
            DownloadShelf(downloads, remember(actions) { DownloadShelfActions(actions.onDownloads, actions.onDownloadedList, actions.onPlayDownload) }, menu)
        }
    }
}

@Composable
private fun DownloadsUi.summary(): String {
    val onPhone = pluralStringResource(R.plurals.library_songs, done.size, done.size)
    val waiting = coming.count { it.state == DownloadState.WAITING }
    return when {
        waiting == 0 -> onPhone
        done.isEmpty() -> stringResource(R.string.downloads_coming_count, waiting)
        else -> stringResource(R.string.downloads_both, onPhone, waiting)
    }
}

/** The way to the user's own server, named by its address. */
@Composable
private fun ServerLink(server: MusicServer, onOpen: () -> Unit) =
    SectionLink(stringResource(R.string.server_title), server.address.removePrefix("https://"), onOpen, Modifier.padding(top = SectionGap))

/** The favourites' covers as one picture, twice as wide as high; pressing it opens them. */
@Composable
private fun Favourites(library: LibraryOverview, onOpen: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Column(
        Modifier
            .padding(top = Space.XLarge, start = Space.Large, end = Space.Large)
            .widthIn(max = widestMosaic())
            .fillMaxWidth()
            .clip(MosaicPressShape)
            .clickable(interactionSource = null, indication = MosaicPress, role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) { }
            .padding(Space.Small),
    ) {
        CoverMosaic(
            library.favouriteCovers,
            Modifier.fillMaxWidth().aspectRatio(2f).clip(MosaicShape).background(colors.hairline).border(1.dp, colors.hairline, MosaicShape),
        )
        LinkWords(
            stringResource(R.string.library_favourites),
            pluralStringResource(R.plurals.library_songs, library.favourites, library.favourites),
            Modifier.padding(top = Space.Medium),
        )
    }
}

/** The playlists side by side, the newest one larger; with none, only the way to make one. */
@Composable
private fun Playlists(playlists: List<UserPlaylist>, onOpen: (PlaylistId) -> Unit, onImport: () -> Unit, onNew: () -> Unit) {
    Column(Modifier.padding(top = SectionGap)) {
        Text(
            stringResource(R.string.library_playlists),
            style = OpenTuneType.Section,
            color = OpenTuneTheme.colors.text,
            modifier = Modifier.padding(horizontal = Space.ScreenEdge).semantics { heading() },
        )
        if (playlists.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = Space.Large, vertical = Space.Medium),
                horizontalArrangement = Arrangement.spacedBy(Space.XSmall),
                verticalAlignment = Alignment.Bottom,
            ) {
                itemsIndexed(playlists, key = { _, playlist -> playlist.id.value }) { index, playlist ->
                    PlaylistSlab(playlist, large = index == 0) { onOpen(playlist.id) }
                }
            }
        }
        NewPlaylistButtons(onNew, onImport, Modifier.padding(horizontal = Space.ScreenEdge, vertical = Space.Small))
    }
}

@Composable
private fun PlaylistSlab(playlist: UserPlaylist, large: Boolean, onOpen: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val side = if (large) LargeSlab else SmallSlab
    Column(
        Modifier
            .clickable(interactionSource = null, indication = SlabPress, role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) { }
            .padding(Space.Small)
            .width(side),
    ) {
        GlassSlab(Modifier.size(side)) { SquareMosaic(playlist.covers, Modifier.fillMaxSize().background(colors.hairline)) }
        SongText(playlist.name, OpenTuneType.Song, Modifier.padding(top = Space.Small), colors.text)
        Text(
            pluralStringResource(R.plurals.library_songs, playlist.songCount, playlist.songCount),
            style = OpenTuneType.Artist,
            color = colors.textSecondary,
        )
    }
}

/** A section's name that opens its page. */
@Composable
internal fun SectionLink(title: String, detail: String?, onOpen: () -> Unit, modifier: Modifier = Modifier) = Box(
    modifier
        .padding(horizontal = Space.Large)
        .fillMaxWidth()
        .clip(LinkShape)
        .clickable(interactionSource = null, indication = LinkPress, role = Role.Button, onClick = onOpen)
        .heightIn(min = ControlSize.Touch)
        .padding(horizontal = Space.Small),
    contentAlignment = Alignment.CenterStart,
) { LinkWords(title, detail) }

@Composable
private fun LinkWords(title: String, detail: String?, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.Small), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = OpenTuneType.Section, color = colors.text, modifier = Modifier.semantics { heading() })
            detail?.let { Text(it, style = OpenTuneType.Artist, color = colors.textSecondary) }
        }
        Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(ControlSize.Icon), tint = colors.textSecondary)
    }
}

@Composable
private fun EmptyLibrary(onFindSong: () -> Unit, onImport: () -> Unit, onNewPlaylist: () -> Unit) = LibraryNotice(
    title = stringResource(R.string.library_empty_title),
    detail = stringResource(R.string.library_empty_detail),
    modifier = Modifier.padding(horizontal = Space.Large, vertical = EmptyTop),
    action = stringResource(R.string.queue_find_song),
    onAction = onFindSong,
) { NewPlaylistButtons(onNewPlaylist, onImport) }

/** The two ways to a new playlist: an empty one, or a copy of one from YouTube Music. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewPlaylistButtons(onNew: () -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier) = FlowRow(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(Space.Small),
    verticalArrangement = Arrangement.spacedBy(Space.Small),
) {
    ChipButton(stringResource(R.string.playlist_new), onNew, icon = R.drawable.ic_add)
    ChipButton(stringResource(R.string.link_title), onImport, icon = R.drawable.ic_link)
}

private val SectionGap = 28.dp
private val EmptyTop = 72.dp
private val LargeSlab = 164.dp
private val SmallSlab = 124.dp
private val MosaicShape = RoundedCornerShape(Corner.Slab)
private val MosaicPressShape = RoundedCornerShape(Corner.Slab + Space.Small)
private val MosaicPress = PressIndication(MosaicPressShape, shrinks = true)
private val SlabPressShape = RoundedCornerShape(Corner.Slab + Space.Small)
private val SlabPress = PressIndication(SlabPressShape, shrinks = true)
private val LinkShape = RoundedCornerShape(14.dp)
private val LinkPress = PressIndication(LinkShape)

/** At most 600 dp, and in a low window (a phone on its side) low enough to show the name under it. */
@Composable
private fun widestMosaic(): Dp {
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return minOf(600.dp, height * MOSAIC_OF_HEIGHT)
}

private const val MOSAIC_OF_HEIGHT = 0.9f
