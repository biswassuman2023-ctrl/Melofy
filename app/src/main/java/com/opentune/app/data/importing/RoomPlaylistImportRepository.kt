package com.opentune.app.data.importing

import android.content.Context
import android.util.Log
import com.opentune.app.R
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.backup.ChosenFiles
import com.opentune.app.data.local.entity.PlaylistImportEntity
import com.opentune.app.data.local.entity.PlaylistImportSongEntity
import com.opentune.app.data.repository.LibraryStore
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.ImportState
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.domain.model.ImportWork
import com.opentune.app.domain.model.ImportedSong
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.PlaylistImport
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.details
import com.opentune.app.domain.repository.PlaylistImportRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Imports, kept in Room until the user is done with them. The search goes on while Melofy lives,
 * whatever is on screen, with one song at a time and [PAUSE] between two. It never starts by itself:
 * after Melofy was closed, the user presses Continue.
 */
@Singleton
internal class RoomPlaylistImportRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val store: LibraryStore,
    private val playlists: UserPlaylistRepository,
    private val finder: SongFinder,
    private val files: ChosenFiles,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : PlaylistImportRepository {

    private val dao = store.database.playlistImportDao()
    private val mutableWork = MutableStateFlow(ImportWork())
    private var job: Job? = null

    override val work: StateFlow<ImportWork> = mutableWork.asStateFlow()

    override val imports: Flow<AppResult<List<PlaylistImport>>> = store.observe("playlist_import", "playlist_import_song") {
        val songs = dao.songs().groupBy { it.importId }
        dao.all().map { import ->
            PlaylistImport(import.importId, import.name, songs[import.importId].orEmpty().map { it.toDomain() }, import.playlistId?.let(::PlaylistId))
        }
    }

    override suspend fun read(address: String): FileOutcome = withContext(io) {
        val text = try {
            files.read(address)
        } catch (_: IOException) {
            return@withContext FileOutcome.UNREADABLE
        }
        val found = readSpotifyFile(text, context.getString(R.string.import_liked_songs))?.takeIf { it.isNotEmpty() }
            ?: return@withContext FileOutcome.NOT_THIS_KIND
        val saved = store.change {
            found.forEachIndexed { index, playlist ->
                val id = UUID.randomUUID().toString()
                dao.insert(PlaylistImportEntity(id, playlist.name, playlistId = null, createdAt = store.now() + index))
                dao.insert(
                    playlist.songs.mapIndexed { position, song ->
                        PlaylistImportSongEntity(id, position, song.title, song.artist, song.album, ImportState.WAITING.name)
                    },
                )
            }
        }
        if (saved is AppResult.Success) FileOutcome.DONE else FileOutcome.UNREADABLE
    }

    @Synchronized
    override fun start(id: String) {
        val before = job
        job = scope.launch(io) {
            before?.cancelAndJoin()
            mutableWork.value = ImportWork(importing = id)
            var stopped: ImportStop? = null
            try {
                stopped = look(id)
            } finally {
                mutableWork.value = ImportWork(stopped = stopped)
            }
        }
    }

    @Synchronized
    override fun stop() {
        job?.cancel()
    }

    override suspend fun lookAgain(id: String) {
        store.change { dao.lookAgain(id) }
        start(id)
    }

    override suspend fun discard(id: String) {
        if (work.value.importing == id) stop()
        store.change { dao.delete(id) }
    }

    /** Until no song of the import waits, or something is in the way. */
    private suspend fun look(id: String): ImportStop? {
        var last = -1
        while (true) {
            val next = try {
                dao.next(id)
            } catch (e: android.database.SQLException) {
                Log.w(TAG, "Reading an import failed (${e::class.simpleName})")
                return ImportStop.NOT_SAVED
            } ?: return null
            // The last one still waits: it wasn't kept after all, and would be looked for again for ever.
            if (next.position <= last) return ImportStop.NOT_SAVED
            last = next.position
            when (val finding = finder.find(next.toDomain())) {
                Finding.NoAnswer -> return ImportStop.NO_ANSWER
                Finding.NoSource -> return ImportStop.NO_SOURCE
                Finding.NotThere -> if (!keep { dao.setState(id, next.position, ImportState.NOT_FOUND.name) }) return ImportStop.NOT_SAVED
                is Finding.Found -> if (!keep { add(id, next.position, finding.song) }) return ImportStop.NOT_SAVED
            }
            delay(PAUSE)
        }
    }

    /** Inside [keep]: the song, the playlist it made and the note that it is done are saved together or not at all. */
    private suspend fun add(id: String, position: Int, song: Song) {
        val import = dao.find(id) ?: return // discarded meanwhile
        // Asked first: a change that fails in here would undo everything around it, too.
        val playlist = import.playlistId?.takeIf { store.database.playlistDao().find(it) != null }
        if (playlist == null) {
            // The first song, or the user has deleted the playlist since.
            val made = playlists.create(import.name, song.details())
            if (made !is AppResult.Success) throw IOException("The playlist couldn't be made")
            dao.setPlaylist(id, made.value.value)
        } else if (playlists.add(PlaylistId(playlist), song.details()) !is AppResult.Success) {
            throw IOException("The song couldn't be added")
        }
        dao.setState(id, position, ImportState.ADDED.name)
    }

    private suspend fun keep(change: suspend () -> Unit): Boolean = store.change(change) is AppResult.Success

    private fun PlaylistImportSongEntity.toDomain() =
        ImportedSong(title, artist, album, ImportState.entries.firstOrNull { it.name == state } ?: ImportState.NOT_FOUND)

    internal companion object {
        const val TAG = "MelofyImport"

        /** So a long playlist is not hundreds of searches at once. */
        val PAUSE = 1.seconds
    }
}
