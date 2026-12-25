package com.opentune.app.ui.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.map
import com.opentune.app.domain.model.DownloadMark
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.UserPlaylist
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.LibraryRestore
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.playback.controller.PlaybackController
import com.opentune.app.ui.components.SongSaving
import com.opentune.app.ui.feature.library.LibraryMessage.About
import com.opentune.app.ui.feature.player.PlaybackOrigins
import com.opentune.app.ui.feature.player.PlayingFrom
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Everything that can be done to the library and with its songs, for the whole app: there is one,
 * it belongs to the activity, and what it has to say is shown wherever the user is by then.
 */
@HiltViewModel
class LibraryActionsViewModel @Inject constructor(
    private val favourites: FavouritesRepository,
    private val playlists: UserPlaylistRepository,
    private val history: PlayHistoryRepository,
    restore: LibraryRestore,
    private val player: PlaybackController,
    private val downloads: DownloadsRepository,
    private val origins: PlaybackOrigins = PlaybackOrigins(),
) : ViewModel(), SongSaving {

    private val told = Channel<LibraryMessage>(Channel.BUFFERED)
    private val star = FavouriteStar(favourites, viewModelScope) { on -> tell(if (on) About.FavouriteNotAdded else About.FavouriteNotRemoved) }
    private val placing = MutableStateFlow<SongDetails?>(null)

    /** Chooses where a shuffled list starts; tests replace it. */
    internal var random: Random = Random.Default

    val messages: Flow<LibraryMessage> = merge(
        told.receiveAsFlow(),
        restore.problem.filterNotNull().onEach { restore.problemTold() }.map { LibraryMessage(About.NotRestored(it)) },
    )

    /** The song a playlist is being chosen for, while the picker is open. */
    val songToPlace: StateFlow<SongDetails?> = placing.asStateFlow()

    /** For the picker. */
    val choices: StateFlow<Loaded<List<UserPlaylist>>> =
        playlists.playlists().asLoaded().stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), Loaded.Loading)

    init {
        restore.start()
    }

    override fun favourite(songId: SongId): Flow<Boolean> = star.shown(songId)

    override fun star(song: SongDetails, on: Boolean) = star.wish(song, on)

    override fun addToFavourites(song: SongDetails) = change({ favourites.add(song) }, About.FavouriteNotAdded) {
        tell(About.FavouriteAdded(song.title))
    }

    override fun removeFromFavourites(song: SongDetails) = change({ favourites.remove(song.id) }, About.FavouriteNotRemoved) { removed ->
        if (removed != null) tell(About.FavouriteRemoved(song.title)) { change({ favourites.restore(removed) }) }
    }

    override fun choosePlaylist(song: SongDetails) {
        placing.value = song
    }

    override fun download(songId: SongId): Flow<DownloadMark> = downloads.mark(songId)

    override fun keepDownload(song: SongDetails) =
        change({ downloads.keep(song).map { downloads.waitsForWifi.first() } }, About.NotDownloaded) { tell(About.Downloading(song.title, it)) }

    override fun removeDownload(song: SongDetails) = change({ downloads.remove(song.id) })

    override fun listDownload(owner: DownloadOwner): Flow<ListDownload> = downloads.list(owner)

    override fun keepList(owner: DownloadOwner) = change({ downloads.keep(owner) }, About.NotDownloaded)

    /** The screen has asked first. */
    override fun releaseList(owner: DownloadOwner) = change({ downloads.release(owner) })

    fun stopChoosing() {
        placing.value = null
    }

    fun addToPlaylist(playlist: UserPlaylist, song: SongDetails) = change({ playlists.add(playlist.id, song) }) { added ->
        tell(if (added) About.AddedToPlaylist(song.title, playlist.name) else About.AlreadyInPlaylist(song.title, playlist.name))
    }

    fun createPlaylist(name: String, firstSong: SongDetails? = null) = change({ playlists.create(name, firstSong) }) {
        tell(if (firstSong == null) About.PlaylistCreated(name) else About.AddedToPlaylist(firstSong.title, name))
    }

    fun renamePlaylist(id: PlaylistId, name: String) = change({ playlists.rename(id, name) })

    /** The screen has asked first. */
    fun deletePlaylist(playlist: UserPlaylist) = change({ playlists.delete(playlist.id) }) { tell(About.PlaylistDeleted(playlist.name)) }

    fun removeFromPlaylist(id: PlaylistId, song: Song) = change({ playlists.remove(id, song.id) }) { removed ->
        if (removed != null) tell(About.RemovedFromPlaylist(song.title)) { change({ playlists.restore(removed) }) }
    }

    fun moveInPlaylist(id: PlaylistId, song: SongId, after: SongId?) = change({ playlists.move(id, song, after) })

    fun removeFromHistory(song: Song) = change({ history.remove(song.id) }) { removed ->
        if (removed != null) tell(About.RemovedFromHistory(song.title)) { change({ history.restore(removed) }) }
    }

    /** The screen has asked first. */
    fun clearHistory() = change({ history.clear() })

    /** Plays the list from [song], in place of the queue; the player names [from] as where it was started. */
    fun playFrom(songs: List<Song>, song: Song, from: PlayingFrom? = null) {
        val index = songs.indexOfFirst { it.id == song.id }
        if (index >= 0) play(from = from, songs = songs) { player.play(songs, index) }
    }

    /** The list from [song]: in its own order, or shuffled with [song] playing first (Home's carousel). */
    fun startFrom(songs: List<Song>, song: Song, shuffled: Boolean, from: PlayingFrom? = null) {
        val index = songs.indexOfFirst { it.id == song.id }
        if (index >= 0) playList(songs, index, shuffled, from)
    }

    /** The whole list from its first song, in its own order. */
    fun playAll(songs: List<Song>, from: PlayingFrom? = null) = playList(songs, start = 0, shuffled = false, from)

    /** The whole list in a random order, from a random song. */
    fun shuffle(songs: List<Song>, from: PlayingFrom? = null) {
        if (songs.isNotEmpty()) playList(songs, random.nextInt(songs.size), shuffled = true, from)
    }

    private fun playList(songs: List<Song>, start: Int, shuffled: Boolean, from: PlayingFrom?) {
        if (songs.isEmpty()) return
        play(from = from, songs = songs) {
            when (val playing = player.play(songs, start)) {
                is AppResult.Success -> player.setShuffle(shuffled)
                is AppResult.Failure -> playing
            }
        }
    }

    fun playNow(song: Song, from: PlayingFrom? = null) = play(from = from, songs = listOf(song)) { player.playNow(song) }

    fun playNext(song: Song) = play(About.PlaysNext(song.title)) { player.playNext(listOf(song)) }

    fun addToQueue(song: Song) = play(About.AddedToQueue(song.title)) { player.addToQueue(listOf(song)) }

    private fun play(done: About? = null, from: PlayingFrom? = null, songs: List<Song> = emptyList(), action: suspend () -> AppResult<Unit>) {
        viewModelScope.launch {
            when (action()) {
                is AppResult.Success -> {
                    from?.let { origins.startedFrom(it, songs.map(Song::id)) }
                    done?.let { tell(it) }
                }
                is AppResult.Failure -> tell(About.PlayerOutOfReach)
            }
        }
    }

    /** Saves a change, even if the app is closed in the same moment; a failure is told as [failed]. */
    private fun <T> change(write: suspend () -> AppResult<T>, failed: About = About.NotSaved, done: (T) -> Unit = {}) {
        viewModelScope.launch {
            when (val result = withContext(NonCancellable) { write() }) {
                is AppResult.Success -> done(result.value)
                is AppResult.Failure -> tell(failed)
            }
        }
    }

    private fun tell(about: About, undo: (() -> Unit)? = null) {
        told.trySend(LibraryMessage(about, undo))
    }
}
