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

/** The Library and its pages. [padding] is the room they must leave free. */
internal fun NavGraphBuilder.libraryPages(
    navController: NavController,
    library: LibraryActionsViewModel,
    padding: () -> PaddingValues,
    onFindSong: () -> Unit,
) {
    val songs = library.songListActions()
    val back: () -> Unit = { navController.popBackStack() }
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
                    onPlayNow = library::playNow,
                    songs = songs,
                )
            }
            LibraryScreen(hiltViewModel(), actions, padding())
        }
    }
    composable<FavouritesRoute> {
        Screen(stringResource(R.string.library_favourites)) {
            val actions = remember(library) { FavouritesActions(back, library::playAll, library::shuffle, library::playFrom, songs) }
            FavouritesScreen(hiltViewModel(), actions, padding())
        }
    }
    composable<DownloadsRoute> {
        Screen(stringResource(R.string.downloads_title)) {
            val actions = remember(library) { FavouritesActions(back, library::playAll, library::shuffle, library::playFrom, songs) }
            DownloadsScreen(hiltViewModel(), actions, padding())
        }
    }
    composable<PlaylistRoute> {
        Screen(stringResource(R.string.playlist_pane)) {
            val actions = remember(library) {
                PlaylistActions(
                    onBack = back,
                    onPlayAll = library::playAll,
                    onShuffle = library::shuffle,
                    onPlayFrom = library::playFrom,
                    onRename = { playlist, name -> library.renamePlaylist(playlist.id, name) },
                    onDelete = {
                        library.deletePlaylist(it)
                        back()
                    },
                    onRemove = { playlist, song -> library.removeFromPlaylist(playlist.id, song) },
                    onMove = { playlist, song, after -> library.moveInPlaylist(playlist.id, song.id, after) },
                    onFindSong = onFindSong,
                    songs = songs,
                )
            }
            PlaylistScreen(hiltViewModel(), actions, padding())
        }
    }
    composable<RecentlyPlayedRoute> {
        Screen(stringResource(R.string.library_recently_played)) {
            val actions = remember(library) {
                RecentlyPlayedActions(back, library::playNow, library::removeFromHistory, { library.clearHistory() }, songs)
            }
            RecentlyPlayedScreen(hiltViewModel(), actions, padding())
        }
    }
}

internal fun LibraryActionsViewModel.songListActions() = SongListActions(::playNext, ::addToQueue, saving = this)

/** Whether [route] is a page opened from the Library. */
fun isLibraryPage(route: NavDestination?): Boolean = route != null &&
    listOf(FavouritesRoute::class, PlaylistRoute::class, RecentlyPlayedRoute::class, DownloadsRoute::class).any { route.hasRoute(it) }
