package com.opentune.app.testing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.FavouriteSong
import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.domain.model.PlayedSong
import com.opentune.app.domain.model.PlaylistContents
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.RemovedFavourite
import com.opentune.app.domain.model.RemovedPlay
import com.opentune.app.domain.model.RemovedPlaylistSong
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.UserPlaylist
import com.opentune.app.domain.model.cover
import com.opentune.app.domain.model.details
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.HistorySettingRepository
import com.opentune.app.domain.repository.LibraryRestore
import com.opentune.app.domain.repository.LibraryViewRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.RestoreProblem
import com.opentune.app.domain.repository.UserPlaylistRepository
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

private val Failed = AppResult.Failure(AppError.Unexpected("can't"))

private fun SongDetails.asSong() =
    Song(id, title, listOfNotNull(artist).map { ArtistCredit(it) }, null, duration, null, setOf(ProviderRef(ProviderId("test"), id.value)))

/** Says the one failure and ends, as the real repositories do, or whatever [value] gives. */
private fun <T> reading(failing: () -> Boolean, value: Flow<T>): Flow<AppResult<T>> = flow {
    if (failing()) emit(Failed) else value.collect { emit(AppResult.Success(it)) }
}

/** Favourites in memory. [failing] makes writes and new reads fail; each write takes [writeTakes]. */
class InMemoryFavourites(vararg songs: Song) : FavouritesRepository {
    val all = MutableStateFlow(songs.mapIndexed { index, song -> FavouriteSong(song, Instant.ofEpochMilli(1_000L - index)) })
    var failing = false
    var writeTakes = 0L
    val writes = mutableListOf<String>()

    override fun favourites(): Flow<AppResult<List<FavouriteSong>>> = reading({ failing }, all)

    override fun isFavourite(songId: SongId): Flow<Boolean> = all.map { list -> list.any { it.song.id == songId } }.distinctUntilChanged()

    override suspend fun add(song: SongDetails): AppResult<Unit> = write("add ${song.id}") {
        if (all.value.none { it.song.id == song.id }) all.update { listOf(FavouriteSong(song.asSong(), Instant.ofEpochMilli(2_000))) + it }
    }

    override suspend fun remove(songId: SongId): AppResult<RemovedFavourite?> = write("remove $songId") {
        val gone = all.value.firstOrNull { it.song.id == songId }
        all.update { list -> list.filterNot { it.song.id == songId } }
        gone?.let { RemovedFavourite(it.song.details(), it.addedAt) }
    }

    override suspend fun restore(removed: RemovedFavourite): AppResult<Unit> = write("restore ${removed.details.id}") {
        all.update { list -> (list + FavouriteSong(removed.details.asSong(), removed.addedAt)).sortedByDescending { it.addedAt } }
    }

    private suspend fun <T> write(what: String, change: () -> T): AppResult<T> {
        delay(writeTakes)
        writes += what
        return if (failing) Failed else AppResult.Success(change())
    }
}

class InMemoryPlayHistory(vararg songs: Song) : PlayHistoryRepository {
    val all = MutableStateFlow(songs.mapIndexed { index, song -> PlayedSong(song, Instant.ofEpochMilli(1_000L - index), 1) })
    var failing = false

    override fun recentlyPlayed(limit: Int): Flow<AppResult<List<PlayedSong>>> = reading({ failing }, all.map { it.take(limit) })

    override suspend fun record(song: SongDetails): AppResult<Unit> = write {
        all.update { listOf(PlayedSong(song.asSong(), Instant.ofEpochMilli(2_000), 1)) + it }
    }

    override suspend fun remove(songId: SongId): AppResult<RemovedPlay?> = write {
        val gone = all.value.firstOrNull { it.song.id == songId }
        all.update { list -> list.filterNot { it.song.id == songId } }
        gone?.let { RemovedPlay(it.song.details(), it.lastPlayedAt, it.playCount) }
    }

    override suspend fun restore(removed: RemovedPlay): AppResult<Unit> = write {
        all.update { list ->
            (list + PlayedSong(removed.details.asSong(), removed.lastPlayedAt, removed.playCount)).sortedByDescending { it.lastPlayedAt }
        }
    }

    override suspend fun clear(): AppResult<Unit> = write { all.value = emptyList() }

    private fun <T> write(change: () -> T): AppResult<T> = if (failing) Failed else AppResult.Success(change())
}

/** Playlists in memory, as name and songs; ids are the names they were made with. */
class InMemoryPlaylists(vararg playlists: Pair<String, List<Song>>) : UserPlaylistRepository {
    val all = MutableStateFlow(playlists.map { (name, songs) -> contents(PlaylistId(name), name, songs) })
    var failing = false

    override fun playlists(): Flow<AppResult<List<UserPlaylist>>> = reading({ failing }, all.map { list -> list.map { it.playlist } })

    override fun playlist(id: PlaylistId): Flow<AppResult<PlaylistContents?>> =
        reading({ failing }, all.map { list -> list.firstOrNull { it.playlist.id == id } })

    override suspend fun create(name: String, firstSong: SongDetails?): AppResult<PlaylistId> = write {
        all.update { listOf(contents(PlaylistId(name), name, listOfNotNull(firstSong?.asSong()))) + it }
        PlaylistId(name)
    }

    override suspend fun rename(id: PlaylistId, name: String): AppResult<Unit> = write { change(id) { contents(id, name, it.songs) } }

    override suspend fun delete(id: PlaylistId): AppResult<Unit> = write { all.update { list -> list.filterNot { it.playlist.id == id } } }

    override suspend fun add(id: PlaylistId, song: SongDetails): AppResult<Boolean> = write {
        val there = songsOf(id).any { it.id == song.id }
        if (!there) songs(id) { it + song.asSong() }
        !there
    }

    override suspend fun remove(id: PlaylistId, songId: SongId): AppResult<RemovedPlaylistSong?> = write {
        val position = songsOf(id).indexOfFirst { it.id == songId }
        songsOf(id).getOrNull(position)?.let { song ->
            songs(id) { it - song }
            RemovedPlaylistSong(id, song.details(), position, Instant.ofEpochMilli(1))
        }
    }

    override suspend fun restore(removed: RemovedPlaylistSong): AppResult<Unit> = write {
        songs(removed.playlist) { it.toMutableList().apply { add(removed.position, removed.details.asSong()) } }
    }

    override suspend fun move(id: PlaylistId, songId: SongId, after: SongId?): AppResult<Unit> = write {
        songs(id) { before ->
            val song = before.first { it.id == songId }
            (before - song).toMutableList().apply { add(indexOfFirst { it.id == after } + 1, song) }
        }
    }

    fun songsOf(id: PlaylistId): List<Song> = all.value.first { it.playlist.id == id }.songs

    private fun songs(id: PlaylistId, edit: (List<Song>) -> List<Song>) = change(id) { contents(id, it.playlist.name, edit(it.songs)) }

    private fun change(id: PlaylistId, edit: (PlaylistContents) -> PlaylistContents) =
        all.update { list -> list.map { if (it.playlist.id == id) edit(it) else it } }

    private fun <T> write(change: () -> T): AppResult<T> = if (failing) Failed else AppResult.Success(change())

    companion object {
        fun contents(id: PlaylistId, name: String, songs: List<Song>) =
            PlaylistContents(UserPlaylist(id, name, songs.size, songs.take(UserPlaylist.COVERS).map { it.cover() }, Instant.EPOCH, Instant.EPOCH), songs)
    }
}

class FakeLibraryRestore(checked: Boolean = true, problem: RestoreProblem? = null) : LibraryRestore {
    override val checked = MutableStateFlow(checked)
    override val problem = MutableStateFlow(problem)
    var told = 0
        private set

    override fun start() = Unit

    override suspend fun problemTold() {
        told++
        problem.value = null
    }
}

class InMemoryHistorySetting(on: Boolean = true) : HistorySettingRepository {
    override val rememberPlays = MutableStateFlow(on)

    override suspend fun setRememberPlays(enabled: Boolean) {
        rememberPlays.value = enabled
    }
}

class InMemoryLibraryView : LibraryViewRepository {
    override val favouritesSort = MutableStateFlow(FavouritesSort.RECENTLY_ADDED)

    override suspend fun setFavouritesSort(sort: FavouritesSort) {
        favouritesSort.value = sort
    }
}
