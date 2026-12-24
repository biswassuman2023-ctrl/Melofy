package com.opentune.app.ui.feature.server

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.AlbumOrder
import com.opentune.app.domain.model.CollectionCard
import com.opentune.app.domain.model.CollectionKind
import com.opentune.app.domain.model.CollectionPage
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.OWN_SERVER
import com.opentune.app.domain.model.ServerAlbum
import com.opentune.app.domain.model.ServerAlbumPage
import com.opentune.app.domain.model.ServerArtist
import com.opentune.app.domain.model.ServerArtistPage
import com.opentune.app.domain.model.Song
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.Choice
import com.opentune.app.ui.components.ChoiceDialog
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.inWell
import com.opentune.app.ui.feature.browse.CollectionContent
import com.opentune.app.ui.feature.browse.CollectionPlay
import com.opentune.app.ui.feature.browse.CollectionTile
import com.opentune.app.ui.feature.browse.PageState
import com.opentune.app.ui.feature.library.LibraryNotice
import com.opentune.app.ui.feature.library.LibraryPage
import com.opentune.app.ui.feature.library.LibrarySongRow
import com.opentune.app.ui.feature.library.RowMenu
import com.opentune.app.ui.feature.library.SongListActions
import com.opentune.app.ui.feature.library.rememberRowMenu
import com.opentune.app.ui.feature.settings.ChoiceTrack
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space
import java.net.URI

/** Where the server's pages lead, and what plays from them. */
@Immutable
class ServerLinks(
    val onBack: () -> Unit = {},
    val onAlbum: (id: String, title: String) -> Unit = { _, _ -> },
    val onArtist: (id: String, name: String) -> Unit = { _, _ -> },
    /** The page where the server is connected. */
    val onServer: () -> Unit = {},
    /** Plays these songs from this one. */
    val onPlayFrom: (List<Song>, Song) -> Unit = { _, _ -> },
    val songs: SongListActions? = null,
)

@Composable
fun ServerLibraryScreen(viewModel: ServerLibraryViewModel, links: ServerLinks, padding: PaddingValues) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    ServerLibraryContent(ui, links, viewModel::show, viewModel::more, viewModel::retry, padding)
}

/** The server's albums as covers, its artists, or all its songs; the next part comes as the end is reached. */
@Composable
fun ServerLibraryContent(
    ui: ServerLibraryUi,
    links: ServerLinks,
    onShow: (ServerLook) -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    padding: PaddingValues,
) {
    val menu = rememberRowMenu()
    val state = rememberLazyListState()
    val columns = coverColumns()
    var choosing by rememberSaveable { mutableStateOf<String?>(null) }
    val more by rememberUpdatedState(onMore)
    val nearEnd by remember { derivedStateOf { state.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - AHEAD } } }
    LaunchedEffect(nearEnd, ui.list) { if (nearEnd) more() }
    LaunchedEffect(ui.look) { if (state.firstVisibleItemIndex > HEAD_ITEMS) state.scrollToItem(0) }
    LibraryPage(stringResource(R.string.server_title), links.onBack, padding, list = state) {
        if (!ui.known) return@LibraryPage
        val server = ui.server
        if (server == null) {
            item(key = "none") { NoServer(links.onServer) }
            return@LibraryPage
        }
        item(key = "server") {
            Text(
                host(server.address),
                style = OpenTuneType.Artist,
                color = OpenTuneTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = Space.Small),
            )
        }
        item(key = "views") {
            ChoiceTrack(
                ServerView.entries,
                ui.look.view,
                { stringResource(it.label) },
                { onShow(ui.look.copy(view = it)) },
                Modifier.padding(horizontal = Space.Small).padding(top = Space.Medium).widthIn(max = 480.dp),
            )
        }
        item(key = "choices") { Choices(ui) { choosing = it } }
        list(ui, links, menu, columns, onRetry)
    }
    links.songs?.let { RowMenu(menu, it) }
    val dismiss = { choosing = null }
    when (choosing) {
        ORDER -> ChoiceDialog(
            stringResource(R.string.server_album_order),
            AlbumOrder.entries.map { order -> Choice(stringResource(order.label), chosen = order == ui.look.order) { onShow(ui.look.copy(order = order)) } },
            dismiss,
        )
        FOLDER -> ChoiceDialog(
            stringResource(R.string.server_folder),
            listOf(Choice(stringResource(R.string.server_all_folders), chosen = ui.look.folder == null) { onShow(ui.look.copy(folder = null)) }) +
                ui.folders.map { folder -> Choice(folder.name, chosen = folder.id == ui.look.folder) { onShow(ui.look.copy(folder = folder.id)) } },
            dismiss,
        )
    }
}

/** Which library of the server, when it has several, and the albums' order. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(ui: ServerLibraryUi, onChoose: (String) -> Unit) {
    val folders = ui.folders.size > 1
    val order = ui.look.view == ServerView.ALBUMS
    if (!folders && !order) return Spacer(Modifier.size(Space.Medium))
    FlowRow(
        Modifier.padding(horizontal = Space.Small, vertical = Space.Medium),
        horizontalArrangement = Arrangement.spacedBy(Space.Small),
        verticalArrangement = Arrangement.spacedBy(Space.Small),
    ) {
        if (folders) {
            val name = ui.folders.firstOrNull { it.id == ui.look.folder }?.name ?: stringResource(R.string.server_all_folders)
            val spoken = stringResource(R.string.server_folder) + ", " + name
            ChipButton(name, { onChoose(FOLDER) }, Modifier.semantics { contentDescription = spoken }, icon = R.drawable.ic_library_music)
        }
        if (order) {
            val name = stringResource(ui.look.order.label)
            val spoken = stringResource(R.string.server_album_order) + ", " + name
            ChipButton(name, { onChoose(ORDER) }, Modifier.semantics { contentDescription = spoken }, icon = R.drawable.ic_sort)
        }
    }
}

private fun LazyListScope.list(ui: ServerLibraryUi, links: ServerLinks, menu: com.opentune.app.ui.feature.library.RowMenuState, columns: Int, onRetry: () -> Unit) {
    val list = ui.list
    when {
        list.isEmpty && list.problem != null -> item(key = "failed") { ServerFailed(list.problem, onRetry, links.onServer) }
        list.isEmpty && list.loading -> item(key = "loading") { AlbumsLoading(columns) }
        list.isEmpty -> item(key = "empty") {
            LibraryNotice(
                stringResource(R.string.server_empty_title),
                stringResource(if (ui.look.view == ServerView.SONGS) R.string.server_no_song_list else R.string.server_empty_detail),
                Modifier.padding(top = Space.XLarge),
            )
        }
        else -> {
            albums(list.albums, columns, links)
            itemsIndexed(list.artists, key = { _, artist -> artist.id }, contentType = { _, _ -> "artist" }) { index, artist ->
                ArtistRow(artist, index, list.artists.size, links)
            }
            itemsIndexed(list.songs, key = { _, song -> song.id.value }, contentType = { _, _ -> "song" }) { index, song ->
                LibrarySongRow(song, index, list.songs.size, menu, onPlay = { links.onPlayFrom(list.songs, song) })
            }
            // The next part, or why it didn't come. What is above stays.
            if (list.loading) item(key = "more") { Loading(stringResource(R.string.browse_loading)) }
            list.problem?.let { problem -> item(key = "stopped") { Stopped(problem, onRetry) } }
        }
    }
}

/** Covers beside each other, as many as fit. */
private fun LazyListScope.albums(albums: List<ServerAlbum>, columns: Int, links: ServerLinks) {
    val rows = albums.chunked(columns)
    itemsIndexed(rows, key = { _, row -> "albums:" + row.first().id }, contentType = { _, _ -> "albums" }) { _, row ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.Small).padding(bottom = Space.Large),
            horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        ) {
            row.forEach { album ->
                val title = album.shownTitle()
                CollectionTile(album.card(title), { links.onAlbum(album.id, title) }, width = androidx.compose.ui.unit.Dp.Unspecified, Modifier.weight(1f))
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun ArtistRow(artist: ServerArtist, index: Int, count: Int, links: ServerLinks) {
    val colors = OpenTuneTheme.colors
    val name = artist.name ?: stringResource(R.string.server_unknown_artist)
    Row(
        Modifier
            .padding(horizontal = Space.Small)
            .inWell(index, count)
            .fillMaxWidth()
            .clickable(interactionSource = null, indication = RowPress, role = Role.Button) { links.onArtist(artist.id, name) }
            .heightIn(min = 68.dp)
            .padding(horizontal = Space.Medium, vertical = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(artist.artwork?.url, name, Modifier.size(52.dp).clip(CircleShape).border(1.dp, colors.hairline, CircleShape))
        Column(Modifier.weight(1f)) {
            SongText(name, OpenTuneType.Song, color = colors.text)
            artist.albumCount?.let { Text(pluralStringResource(R.plurals.server_albums, it, it), style = OpenTuneType.Artist, color = colors.textSecondary) }
        }
        Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(20.dp), tint = colors.textSecondary)
    }
}

/** An artist's page: their albums. */
@Composable
fun ServerArtistScreen(viewModel: ServerArtistViewModel, links: ServerLinks, padding: PaddingValues) {
    val page by viewModel.page.collectAsStateWithLifecycle()
    ServerArtistContent(viewModel.name, page, links, viewModel::retry, padding)
}

@Composable
fun ServerArtistContent(name: String, page: PageState<ServerArtistPage>, links: ServerLinks, onRetry: () -> Unit, padding: PaddingValues) {
    val columns = coverColumns()
    LibraryPage(name, links.onBack, padding) {
        when (page) {
            PageState.Loading -> item(key = "loading") { AlbumsLoading(columns, Modifier.padding(top = Space.Large)) }
            is PageState.Failed -> item(key = "failed") { ServerFailed(page.error(), onRetry, links.onServer) }
            is PageState.Ready -> {
                val albums = page.value.albums
                item(key = "count") {
                    Text(
                        pluralStringResource(R.plurals.server_albums, albums.size, albums.size),
                        style = OpenTuneType.Artist,
                        color = OpenTuneTheme.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = Space.Small).padding(bottom = Space.Large),
                    )
                }
                albums(albums, columns, links)
            }
        }
    }
}

/** An album's page: the same one as any album's in Melofy, from the user's own server. */
@Composable
fun ServerAlbumScreen(viewModel: ServerAlbumViewModel, links: ServerLinks, play: CollectionPlay, padding: PaddingValues) {
    val page by viewModel.page.collectAsStateWithLifecycle()
    ServerAlbumContent(viewModel.title, page, links, play, viewModel::retry, padding)
}

@Composable
fun ServerAlbumContent(title: String, page: PageState<ServerAlbumPage>, links: ServerLinks, play: CollectionPlay, onRetry: () -> Unit, padding: PaddingValues) {
    val failed = page as? PageState.Failed
    val album = (page as? PageState.Ready)?.value
    when {
        failed != null || album?.songs?.isEmpty() == true -> LibraryPage(title, links.onBack, padding) {
            item(key = "failed") { ServerFailed(failed?.error() ?: AppError.NotFound, onRetry, links.onServer) }
        }
        else -> {
            val shown = if (album == null) {
                PageState.Loading
            } else {
                val count = pluralStringResource(R.plurals.library_songs, album.songs.size, album.songs.size)
                PageState.Ready(CollectionPage(album.album.card(title), album.songs, listOfNotNull(album.album.year?.toString(), count, stringResource(R.string.server_title)).joinToString(" • ")))
            }
            CollectionContent(title, shown, play, links.onBack, onRetry, padding)
        }
    }
}

@Composable
private fun NoServer(onServer: () -> Unit) = LibraryNotice(
    stringResource(R.string.server_none_title),
    stringResource(R.string.server_none_detail),
    Modifier.padding(top = Space.XLarge),
    action = stringResource(R.string.server_open_page),
    onAction = onServer,
)

/** Nothing came: the server is away, no longer has it, or refused. */
@Composable
private fun ServerFailed(problem: AppError, onRetry: () -> Unit, onServer: () -> Unit) {
    val (title, detail) = when (problem) {
        AppError.Network -> R.string.server_away_title to R.string.server_away_detail
        AppError.NotFound -> R.string.server_gone_title to R.string.server_gone_detail
        else -> R.string.server_refused_title to R.string.server_refused_detail
    }
    LibraryNotice(
        stringResource(title),
        stringResource(detail),
        Modifier.padding(top = Space.XLarge),
        action = stringResource(R.string.search_try_again).takeIf { problem != AppError.NotFound },
        onAction = onRetry,
        failed = true,
    ) { ChipButton(stringResource(R.string.server_open_page), onServer) }
}

@Composable
private fun Stopped(problem: AppError, onRetry: () -> Unit) = Column(
    Modifier.padding(horizontal = Space.Small, vertical = Space.Large),
    verticalArrangement = Arrangement.spacedBy(Space.Small),
) {
    Text(
        stringResource(if (problem == AppError.Network) R.string.server_away_title else R.string.server_refused_title),
        style = OpenTuneType.Body,
        color = OpenTuneTheme.colors.textSecondary,
    )
    ChipButton(stringResource(R.string.search_try_again), onRetry)
}

@Composable
private fun Loading(words: String) =
    Text(words, style = OpenTuneType.Artist, color = OpenTuneTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = Space.Small, vertical = Space.Large))

/** Shapes where the covers will be. */
@Composable
private fun AlbumsLoading(columns: Int, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.browse_loading)
    Column(modifier.padding(horizontal = Space.Small).semantics(mergeDescendants = true) { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(Space.XLarge)) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.Medium)) {
                repeat(columns) { Artwork(null, "", Modifier.weight(1f).aspectRatioOne().clip(CoverShape)) }
            }
        }
    }
}

private fun Modifier.aspectRatioOne() = this.then(Modifier.heightIn(min = 150.dp))

@Composable
private fun ServerAlbum.shownTitle(): String = title ?: stringResource(R.string.server_unknown_album)

@Composable
private fun ServerAlbum.card(title: String) = CollectionCard(
    CollectionRef(OWN_SERVER, id),
    CollectionKind.ALBUM,
    title,
    artist ?: stringResource(R.string.server_unknown_artist),
    artwork,
)

private fun PageState.Failed.error(): AppError = when {
    offline -> AppError.Network
    gone -> AppError.NotFound
    else -> AppError.Unexpected("")
}

/** Two covers beside each other on a phone, one with very large text, more on something wider. */
@Composable
private fun coverColumns(): Int {
    val density = LocalDensity.current
    val width = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    return ((width / (COVER_ROOM * density.fontScale.coerceAtLeast(1f))).toInt()).coerceIn(1, 6)
}

/** The server's name, without what every address has. */
private fun host(address: String): String = runCatching { URI(address).host }.getOrNull() ?: address

private val ServerView.label: Int
    get() = when (this) {
        ServerView.ALBUMS -> R.string.server_view_albums
        ServerView.ARTISTS -> R.string.server_view_artists
        ServerView.SONGS -> R.string.server_view_songs
    }

private val AlbumOrder.label: Int
    get() = when (this) {
        AlbumOrder.NAME -> R.string.server_order_name
        AlbumOrder.ARTIST -> R.string.server_order_artist
        AlbumOrder.NEWEST -> R.string.server_order_newest
    }

private const val ORDER = "order"
private const val FOLDER = "folder"

/** How many rows before the end the next part is asked for. */
private const val AHEAD = 6

/** Title, server, views and choices. */
private const val HEAD_ITEMS = 4
private val COVER_ROOM = 172.dp
private val RowPress = PressIndication(RoundedCornerShape(16.dp))
private val CoverShape = RoundedCornerShape(20.dp)
