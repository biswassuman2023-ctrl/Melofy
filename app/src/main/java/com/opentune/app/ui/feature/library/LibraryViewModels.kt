package com.opentune.app.ui.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.dispatcher.DefaultDispatcher
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.core.common.result.map
import com.opentune.app.domain.model.CoverOf
import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.domain.model.PlaylistContents
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.UserPlaylist
import com.opentune.app.domain.model.cover
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.LibraryRestore
import com.opentune.app.domain.repository.LibraryViewRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.PlaylistRefreshRepository
import com.opentune.app.domain.repository.ServerLibraryRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the Library shows first: each part only if there is something in it. */
@Immutable
data class LibraryOverview(
    val favourites: Int = 0,
    /** The newest favourites' covers, up to five. */
    val favouriteCovers: List<CoverOf> = emptyList(),
    val playlists: List<UserPlaylist> = emptyList(),
    /** The last few songs played. */
    val recent: List<Song> = emptyList(),
    /** Songs on the phone, and on their way to it. */
    val downloads: DownloadsUi = DownloadsUi(),
    /** The user's own server, when it can be looked through. */
    val server: MusicServer? = null,
) {
    val isEmpty: Boolean get() = favourites == 0 && playlists.isEmpty() && recent.isEmpty() && downloads.isEmpty
}

/** A list of the library that is read again when the user asks to. */
abstract class LibraryPageViewModel<T>(private val restore: LibraryRestore) : ViewModel() {
    private val attempt = MutableStateFlow(0)

    fun retry() {
        attempt.value++
    }

    protected fun shown(read: () -> Flow<AppResult<T>>): StateFlow<Loaded<T>> {
        restore.start()
        return loading(restore.checked, attempt, read)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), Loaded.Loading)
    }

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    favourites: FavouritesRepository,
    playlists: UserPlaylistRepository,
    history: PlayHistoryRepository,
    restore: LibraryRestore,
    downloads: DownloadsRepository,
    server: ServerLibraryRepository,
) : LibraryPageViewModel<LibraryOverview>(restore) {

    val ui: StateFlow<Loaded<LibraryOverview>> = shown {
        val library = combine(favourites.favourites(), playlists.playlists(), history.recentlyPlayed(RECENT), server.server) { kept, lists, played, server ->
            if (kept is AppResult.Success && lists is AppResult.Success && played is AppResult.Success) {
                AppResult.Success(
                    LibraryOverview(
                        favourites = kept.value.size,
                        favouriteCovers = kept.value.take(UserPlaylist.COVERS).map { it.song.cover() },
                        playlists = lists.value,
                        recent = played.value.map { it.song },
                        server = server,
                    ),
                )
            } else {
                listOf(kept, lists, played).filterIsInstance<AppResult.Failure>().first()
            }
        }
        // Apart, because a running download speaks four times a second.
        combine(library, downloads.asUi(favourites, playlists)) { shown, files -> shown.map { it.copy(downloads = files.getOrNull() ?: DownloadsUi()) } }
    }

    private companion object {
        const val RECENT = 5
    }
}

/** The favourites in the chosen order. */
@Immutable
data class FavouritesUi(val songs: List<Song> = emptyList(), val sort: FavouritesSort = FavouritesSort.RECENTLY_ADDED)

@HiltViewModel
class FavouritesViewModel @Inject constructor(
    favourites: FavouritesRepository,
    private val view: LibraryViewRepository,
    restore: LibraryRestore,
    @DefaultDispatcher sorting: CoroutineDispatcher,
) : LibraryPageViewModel<FavouritesUi>(restore) {

    val ui: StateFlow<Loaded<FavouritesUi>> = shown {
        combine(favourites.favourites(), view.favouritesSort) { result, sort ->
            result.map { songs -> FavouritesUi(songs.sortedFor(sort).map { it.song }, sort) }
        }.flowOn(sorting)
    }

    fun sortBy(sort: FavouritesSort) {
        viewModelScope.launch { appResultOf { view.setFavouritesSort(sort) } }
    }
}

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    playlists: UserPlaylistRepository,
    restore: LibraryRestore,
    saved: SavedStateHandle,
    refresh: PlaylistRefreshRepository,
) : LibraryPageViewModel<PlaylistContents?>(restore) {

    /** `PlaylistRoute.id`. */
    val id = PlaylistId(checkNotNull(saved.get<String>("id")))

    /** Whether it was imported, and can be compared with where it came from. */
    val imported: StateFlow<Boolean> = refresh.isImported(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Null once the playlist is gone. */
    val ui: StateFlow<Loaded<PlaylistContents?>> = shown { playlists.playlist(id) }
}

@HiltViewModel
class RecentlyPlayedViewModel @Inject constructor(
    history: PlayHistoryRepository,
    restore: LibraryRestore,
) : LibraryPageViewModel<List<Song>>(restore) {

    val ui: StateFlow<Loaded<List<Song>>> = shown {
        history.recentlyPlayed().map { result -> result.map { songs -> songs.map { it.song } } }
    }
}
