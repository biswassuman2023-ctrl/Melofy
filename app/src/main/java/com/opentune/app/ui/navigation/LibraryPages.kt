package com.opentune.app.ui.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.opentune.app.R
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.ui.feature.browse.CollectionPlay
import com.opentune.app.ui.feature.importing.FileImportViewModel
import com.opentune.app.ui.feature.importing.ImportActions
import com.opentune.app.ui.feature.importing.ImportRoute
import com.opentune.app.ui.feature.importing.ImportScreen
import com.opentune.app.ui.feature.importing.ImportViewModel
import com.opentune.app.ui.feature.library.DownloadsScreen
import com.opentune.app.ui.feature.library.FavouritesActions
import com.opentune.app.ui.feature.library.FavouritesScreen
import com.opentune.app.ui.feature.library.LibraryActionsViewModel
import com.opentune.app.ui.feature.library.LibraryScreen
import com.opentune.app.ui.feature.library.LibraryScreenActions
import com.opentune.app.ui.feature.library.PlaylistActions
import com.opentune.app.ui.feature.library.PlaylistScreen
import com.opentune.app.ui.feature.library.RecentlyPlayedActions
import com.opentune.app.ui.feature.library.RecentlyPlayedScreen
import com.opentune.app.ui.feature.library.SongListActions
import com.opentune.app.ui.feature.player.PlayingFrom
import com.opentune.app.ui.feature.refresh.RefreshScreen
import com.opentune.app.ui.feature.server.ServerAlbumScreen
import com.opentune.app.ui.feature.server.ServerAlbumViewModel
import com.opentune.app.ui.feature.server.ServerArtistScreen
import com.opentune.app.ui.feature.server.ServerArtistViewModel
import com.opentune.app.ui.feature.server.ServerLibraryScreen
import com.opentune.app.ui.feature.server.ServerLinks

/** The Library and its pages. [padding] is the room they must leave free. */
internal fun NavGraphBuilder.libraryPages(
    navController: NavController,
    library: LibraryActionsViewModel,
    imports: ImportViewModel,
    files: FileImportViewModel,
    padding: () -> PaddingValues,
    onFindSong: () -> Unit,
    onSources: () -> Unit,
    onServer: () -> Unit,
) {
    val songs = library.songListActions()
    val back: () -> Unit = { navController.popBackStack() }
    val openDownloadedList: (DownloadOwner) -> Unit = { owner ->
        navController.navigate(if (owner is DownloadOwner.Playlist) PlaylistRoute(owner.id.value) else FavouritesRoute) { launchSingleTop = true }
    }
    composable<LibraryRoute> {
        Screen(stringResource(TopLevelDestination.LIBRARY.labelRes)) {
            val actions = remember(library) {
                LibraryScreenActions(
                    onFavourites = { navController.navigate(FavouritesRoute) { launchSingleTop = true } },
                    onPlaylist = { navController.navigate(PlaylistRoute(it.value)) { launchSingleTop = true } },
                    onRecentlyPlayed = { navController.navigate(RecentlyPlayedRoute) { launchSingleTop = true } },
                    onDownloads = { navController.navigate(DownloadsRoute) { launchSingleTop = true } },
                    onFindSong = onFindSong,
                    onCreatePlaylist = { library.createPlaylist(it) },
                    onServer = { navController.navigate(ServerLibraryRoute) { launchSingleTop = true } },
                    onImportPlaylist = { navController.navigate(ImportPlaylistRoute) { launchSingleTop = true } },
                    onPlayNow = { library.playNow(it, PlayingFrom.RecentlyPlayed) },
                    onDownloadedList = openDownloadedList,
                    onPlayDownload = { all, song -> library.playFrom(all, song, PlayingFrom.Downloads) },
                    songs = songs,
                )
            }
            LibraryScreen(hiltViewModel(), actions, padding())
        }
    }
    composable<FavouritesRoute> {
        Screen(stringResource(R.string.library_favourites)) {
            val actions = remember(library) { library.listActions(back, PlayingFrom.Favourites, songs) }
            FavouritesScreen(hiltViewModel(), actions, padding())
        }
    }
    composable<DownloadsRoute> {
        Screen(stringResource(R.string.downloads_title)) {
            val actions = remember(library) { library.listActions(back, PlayingFrom.Downloads, songs) }
            DownloadsScreen(hiltViewModel(), actions, openDownloadedList, padding())
        }
    }
    val serverLinks = ServerLinks(
        onBack = back,
        onAlbum = { id, title -> navController.navigate(ServerAlbumRoute(id, title)) { launchSingleTop = true } },
        onArtist = { id, name -> navController.navigate(ServerArtistRoute(id, name)) { launchSingleTop = true } },
        onServer = onServer,
        onPlayFrom = { all, song -> library.startFrom(all, song, false, PlayingFrom.MusicServer) },
        songs = songs,
    )
    composable<ServerLibraryRoute> {
        Screen(stringResource(R.string.server_title)) { ServerLibraryScreen(hiltViewModel(), serverLinks, padding()) }
    }
    composable<ServerArtistRoute> {
        val viewModel = hiltViewModel<ServerArtistViewModel>()
        Screen(viewModel.name) { ServerArtistScreen(viewModel, serverLinks, padding()) }
    }
    composable<ServerAlbumRoute> {
        val viewModel = hiltViewModel<ServerAlbumViewModel>()
        Screen(viewModel.title) { ServerAlbumScreen(viewModel, serverLinks, remember(library, viewModel) { library.collectionPlay(viewModel.title) }, padding()) }
    }
    composable<PlaylistRoute> {
        Screen(stringResource(R.string.playlist_pane)) {
            val actions = remember(library) {
                PlaylistActions(
                    onBack = back,
                    onPlayAll = { playlist, all -> library.playAll(all, PlayingFrom.Playlist(playlist.name)) },
                    onShuffle = { playlist, all -> library.shuffle(all, PlayingFrom.Playlist(playlist.name)) },
                    onPlayFrom = { playlist, all, song -> library.playFrom(all, song, PlayingFrom.Playlist(playlist.name)) },
                    onRename = { playlist, name -> library.renamePlaylist(playlist.id, name) },
                    onDelete = {
                        library.deletePlaylist(it)
                        back()
                    },
                    onRemove = { playlist, song -> library.removeFromPlaylist(playlist.id, song) },
                    onMove = { playlist, song, after -> library.moveInPlaylist(playlist.id, song.id, after) },
                    onFindSong = onFindSong,
                    songs = songs,
                    onCheck = { navController.navigate(PlaylistRefreshRoute(it.id.value, it.name)) { launchSingleTop = true } },
                )
            }
            PlaylistScreen(hiltViewModel(), actions, padding())
        }
    }
    composable<PlaylistRefreshRoute> {
        Screen(stringResource(R.string.refresh_title)) {
            val newFile = {
                files.setRoute(ImportRoute.FILE)
                navController.navigate(ImportPlaylistRoute) { launchSingleTop = true }
            }
            RefreshScreen(hiltViewModel(), back, newFile, onSources, padding())
        }
    }
    composable<ImportPlaylistRoute> {
        Screen(stringResource(R.string.link_title)) {
            val actions = remember(imports, files, navController) {
                ImportActions(
                    onBack = back,
                    onOpen = imports::open,
                    onGoOn = imports::goOn,
                    onSave = imports::save,
                    onDiscard = imports::discard,
                    onShow = imports::show,
                    onStartOver = imports::startOver,
                    onRetry = imports::retry,
                    // Back from the playlist leads to the Library: the import is over.
                    onPlaylist = {
                        navController.navigate(PlaylistRoute(it.value)) { popUpTo<ImportPlaylistRoute> { inclusive = true } }
                        imports.startOver()
                    },
                    onSources = onSources,
                    onRoute = files::setRoute,
                )
            }
            ImportScreen(imports, files, actions, padding())
        }
    }
    composable<RecentlyPlayedRoute> {
        Screen(stringResource(R.string.library_recently_played)) {
            val actions = remember(library) {
                RecentlyPlayedActions(back, { library.playNow(it, PlayingFrom.RecentlyPlayed) }, library::removeFromHistory, { library.clearHistory() }, songs)
            }
            RecentlyPlayedScreen(hiltViewModel(), actions, padding())
        }
    }
}

/** Favourites' and Downloads' list actions, naming [from] as where their songs are played from. */
private fun LibraryActionsViewModel.listActions(back: () -> Unit, from: PlayingFrom, songs: SongListActions) = FavouritesActions(
    back,
    { playAll(it, from) },
    { shuffle(it, from) },
    { all, song -> playFrom(all, song, from) },
    songs,
)

/** What an album's or playlist's page can play, naming [title] as where its songs are played from. */
internal fun LibraryActionsViewModel.collectionPlay(title: String): CollectionPlay {
    val from = PlayingFrom.Playlist(title)
    return CollectionPlay(
        onPlay = { songs, song, shuffled ->
            when {
                song != null -> startFrom(songs, song, shuffled, from)
                shuffled -> shuffle(songs, from)
                else -> playAll(songs, from)
            }
        },
        songs = songListActions(),
    )
}

internal fun LibraryActionsViewModel.songListActions() = SongListActions(::playNext, ::addToQueue, saving = this)

/** Whether [route] is a page opened from the Library. */
fun isLibraryPage(route: NavDestination?): Boolean = route != null &&
    listOf(
        FavouritesRoute::class, PlaylistRoute::class, RecentlyPlayedRoute::class, DownloadsRoute::class, ImportPlaylistRoute::class,
        ServerLibraryRoute::class, ServerArtistRoute::class, ServerAlbumRoute::class, PlaylistRefreshRoute::class,
    ).any { route.hasRoute(it) }
