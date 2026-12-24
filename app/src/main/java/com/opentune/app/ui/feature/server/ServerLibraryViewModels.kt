package com.opentune.app.ui.feature.server

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.map
import com.opentune.app.domain.model.AlbumOrder
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.ServerAlbum
import com.opentune.app.domain.model.ServerAlbumPage
import com.opentune.app.domain.model.ServerArtist
import com.opentune.app.domain.model.ServerArtistPage
import com.opentune.app.domain.model.ServerFolder
import com.opentune.app.domain.model.ServerPart
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.repository.ServerLibraryRepository
import com.opentune.app.ui.feature.browse.PageViewModel
import com.opentune.app.ui.navigation.ServerAlbumRoute
import com.opentune.app.ui.navigation.ServerArtistRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ServerView { ALBUMS, ARTISTS, SONGS }

/** What is being looked at. Each keeps its own list while the page is open. */
@Immutable
data class ServerLook(val view: ServerView = ServerView.ALBUMS, val folder: String? = null, val order: AlbumOrder = AlbumOrder.NAME)

/** One list as far as it has come. */
@Immutable
data class ServerList(
    val albums: List<ServerAlbum> = emptyList(),
    val artists: List<ServerArtist> = emptyList(),
    val songs: List<Song> = emptyList(),
    val loading: Boolean = true,
    val more: Boolean = false,
    /** Why the last part didn't come; what came before it stays. */
    val problem: AppError? = null,
    /** How many the server has been asked for, unlike what is shown when it repeats itself. */
    val asked: Int = 0,
) {
    val isEmpty: Boolean get() = albums.isEmpty() && artists.isEmpty() && songs.isEmpty()
}

@Immutable
data class ServerLibraryUi(
    /** Null once the server was disconnected or turned off. */
    val server: MusicServer? = null,
    val known: Boolean = false,
    val look: ServerLook = ServerLook(),
    val folders: List<ServerFolder> = emptyList(),
    val list: ServerList = ServerList(),
)

/** The user's own server, looked through by albums, artists and songs, a part at a time. */
@HiltViewModel
class ServerLibraryViewModel @Inject constructor(private val library: ServerLibraryRepository) : ViewModel() {

    private val look = MutableStateFlow(ServerLook())
    private val folders = MutableStateFlow<List<ServerFolder>>(emptyList())
    private val lists = MutableStateFlow<Map<ServerLook, ServerList>>(emptyMap())

    val ui: StateFlow<ServerLibraryUi> = combine(library.server, look, folders, lists) { server, look, folders, lists ->
        ServerLibraryUi(server, true, look, folders, lists[look.key()] ?: ServerList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), ServerLibraryUi())

    init {
        // Most servers have one library; the choice only appears with two or more.
        viewModelScope.launch { (library.folders() as? AppResult.Success)?.let { folders.value = it.value } }
        show(ServerLook())
    }

    fun show(wanted: ServerLook) {
        look.value = wanted
        if (wanted.key() !in lists.value) load(wanted.key())
    }

    /** The end of the list came into view. */
    fun more() {
        val now = lists.value[look.value.key()] ?: return
        if (now.more && !now.loading && now.problem == null) load(look.value.key())
    }

    fun retry() {
        if (lists.value[look.value.key()]?.problem != null) load(look.value.key())
    }

    private fun load(key: ServerLook) {
        val before = lists.value[key] ?: ServerList()
        lists.update { it + (key to before.copy(loading = true, problem = null)) }
        viewModelScope.launch {
            val answer: AppResult<ServerList> = when (key.view) {
                ServerView.ALBUMS -> library.albums(key.folder, key.order, before.asked).map { before.add(it, albums = it.items) }
                ServerView.SONGS -> library.songs(key.folder, before.asked).map { before.add(it, songs = it.items) }
                ServerView.ARTISTS -> library.artists(key.folder).map { ServerList(artists = it.distinctBy(ServerArtist::id), loading = false) }
            }
            val next = when (answer) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> before.copy(loading = false, problem = answer.error)
            }
            lists.update { it + (key to next) }
        }
    }

    private fun ServerList.add(part: ServerPart<*>, albums: List<ServerAlbum> = emptyList(), songs: List<Song> = emptyList()) = copy(
        // Something added on the server meanwhile moves the rest along, so a part can repeat the last one.
        albums = (this.albums + albums).distinctBy { it.id },
        songs = (this.songs + songs).distinctBy { it.id },
        loading = false,
        more = part.more,
        problem = null,
        asked = asked + part.items.size,
    )

    /** Only albums have an order to choose. */
    private fun ServerLook.key() = if (view == ServerView.ALBUMS) this else copy(order = AlbumOrder.NAME)

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}

/** An artist on the server and their albums. */
@HiltViewModel
class ServerArtistViewModel @Inject constructor(saved: SavedStateHandle, library: ServerLibraryRepository) :
    PageViewModel<ServerArtistPage>(load = { library.artist(saved.toRoute<ServerArtistRoute>().id) }) {
    val name: String = saved.toRoute<ServerArtistRoute>().name
}

/** An album on the server and its songs. */
@HiltViewModel
class ServerAlbumViewModel @Inject constructor(saved: SavedStateHandle, library: ServerLibraryRepository) :
    PageViewModel<ServerAlbumPage>(load = { library.album(saved.toRoute<ServerAlbumRoute>().id) }) {
    val title: String = saved.toRoute<ServerAlbumRoute>().title
}
