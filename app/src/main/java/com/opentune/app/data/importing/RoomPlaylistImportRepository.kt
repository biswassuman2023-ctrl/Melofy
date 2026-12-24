package com.opentune.app.data.importing

import android.content.Context
import android.util.Log
import com.opentune.app.R
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.data.backup.ChosenFiles
import com.opentune.app.data.local.dao.FileCounts
import com.opentune.app.data.local.entity.PlaylistEntity
import com.opentune.app.data.local.entity.PlaylistImportEntity
import com.opentune.app.data.local.entity.PlaylistImportSongEntity
import com.opentune.app.data.local.entity.PlaylistSongEntity
import com.opentune.app.data.repository.LibraryStore
import com.opentune.app.domain.model.FileFilter
import com.opentune.app.domain.model.FileImport
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.FileReading
import com.opentune.app.domain.model.FileSongState
import com.opentune.app.domain.model.FileSongs
import com.opentune.app.domain.model.FileStage
import com.opentune.app.domain.model.FileTask
import com.opentune.app.domain.model.FileTrack
import com.opentune.app.domain.model.FileWork
import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.SongChoices
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.repository.PlaylistImportRepository
import com.opentune.app.domain.repository.SongIdentityRepository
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Playlists from Spotify's file, kept in Room (the rows without a source) until the user is done with
 * them. The file itself is only ever in memory, while it is read. Songs are looked for one at a time
 * with [PAUSE] between two, while Melofy lives and whatever is on screen; after Melofy was closed, the
 * user presses Continue. [save] then makes the playlist in one transaction: all of it or none.
 */
@Singleton
internal class RoomPlaylistImportRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val store: LibraryStore,
    private val identity: SongIdentityRepository,
    private val finder: SongFinder,
    private val files: ChosenFiles,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : PlaylistImportRepository {

    private val dao = store.database.playlistImportDao()
    private val playlists = store.database.playlistDao()
    private val mutableWork = MutableStateFlow(FileWork())
    private var job: Job? = null

    /** Tests look for long playlists without the wait. */
    internal var pause = PAUSE

    override val work: StateFlow<FileWork> = mutableWork.asStateFlow()

    override val imports: Flow<AppResult<List<FileImport>>> = store.observe("playlist_import", "playlist_import_song", "playlist") {
        val all = dao.fromFiles()
        val counts = dao.fileCounts().associateBy { it.importId }
        val made = all.mapNotNull { it.playlistId }.distinct().mapNotNull { playlists.find(it) }.associateBy { it.playlistId }
        all.map { import ->
            FileImport(
                id = import.importId,
                name = import.name,
                stage = import.fileStage,
                songs = counts[import.importId]?.toDomain() ?: FileSongs(),
                artworkUrl = dao.firstArtwork(import.importId),
                playlist = import.playlistId?.takeIf { it in made }?.let(::PlaylistId),
                earlier = all.firstNotNullOfOrNull { other ->
                    made[other.playlistId]?.name.takeIf { other !== import && import.sourceId != null && other.sourceId == import.sourceId }
                },
            )
        }
    }

    override fun tracks(id: String, filter: FileFilter, limit: Int): Flow<List<FileTrack>> = store.observe("playlist_import_song") {
        val (states, picked) = filter.rows()
        dao.inState(id, states.map { it.name }, picked, limit).map { it.toDomain() }
    }.map { it.getOrNull().orEmpty() }

    override fun track(id: String, position: Int): Flow<FileTrack?> =
        store.observe("playlist_import_song") { dao.song(id, position)?.toDomain() }.map { it.getOrNull() }

    override suspend fun read(addresses: List<String>): FileReading = withContext(io) {
        val liked = context.getString(R.string.import_liked_songs)
        val found = mutableListOf<SpotifyPlaylist>()
        var skipped = 0
        var trouble = FileOutcome.NOT_THIS_KIND
        addresses.distinct().forEach { address ->
            try {
                val playlists = readSpotifyFile(files.bytes(address), liked)
                if (playlists.isNullOrEmpty()) skipped++ else found += playlists
            } catch (_: IOException) {
                skipped++
                trouble = FileOutcome.UNREADABLE
            }
        }
        val playlists = found.map { it to it.fingerprint() }.distinctBy { it.second }
        if (playlists.isEmpty()) return@withContext FileReading(trouble)
        val saved = store.change { keep(playlists) }.getOrNull() ?: return@withContext FileReading(FileOutcome.UNREADABLE)
        FileReading(FileOutcome.DONE, saved, skipped)
    }

    /** A playlist that is waiting here already isn't put here twice; ones nobody touched make room. */
    private suspend fun keep(playlists: List<Pair<SpotifyPlaylist, String>>): List<String> {
        dao.deleteUntouched(playlists.map { it.second }.take(MOST_KEPT))
        val waiting = dao.fromFiles().filter { it.fileStage != FileStage.DONE }.associateBy { it.sourceId }
        val now = store.now()
        return playlists.mapIndexed { index, (playlist, fingerprint) ->
            waiting[fingerprint]?.let { return@mapIndexed it.importId }
            val id = UUID.randomUUID().toString()
            // The newest stand first, so the file's first playlist is the newest.
            val created = now + playlists.size - index
            dao.insert(
                PlaylistImportEntity(id, playlist.name, playlistId = null, createdAt = created, sourceId = fingerprint, total = playlist.entries.size, stage = FileStage.READ.name),
            )
            playlist.entries.toRows(id).foundBefore(playlist.name).chunked(CHUNK).forEach { dao.insert(it) }
            id
        }
    }

    /** Songs that were in this playlist in an earlier file keep what was found or chosen for them then. */
    private suspend fun List<PlaylistImportSongEntity>.foundBefore(name: String): List<PlaylistImportSongEntity> {
        val earlier = dao.fromFiles().firstOrNull { it.name == name && it.fileStage == FileStage.DONE } ?: return this
        val known = dao.songs(earlier.importId, 0, Int.MAX_VALUE).filter { it.state == FileSongState.ADDED.name && it.found != null }
            .associateBy { Triple(it.title, it.artist, it.album) }
        return map { row ->
            val before = known[Triple(row.title, row.artist, row.album)].takeIf { row.state == FileSongState.WAITING.name } ?: return@map row
            row.copy(state = FileSongState.MATCHED.name, externalId = before.externalId, artworkUrl = before.artworkUrl, found = before.found, choices = before.choices)
        }
    }

    override fun look(id: String) = begin(FileWork(FileTask.LOOKING, id)) { lookFor(id) }

    override fun save(id: String) = begin(FileWork(FileTask.SAVING, id)) { if (makePlaylist(id)) null else ImportStop.NOT_SAVED }

    @Synchronized
    override fun pause() {
        if (mutableWork.value.task == FileTask.LOOKING) job?.cancel()
    }

    override suspend fun lookAgain(id: String) {
        store.change { dao.lookAgain(id) }
        look(id)
    }

    override suspend fun pick(id: String, position: Int, picked: Boolean) {
        store.change { dao.pick(id, position, picked) }
    }

    override suspend fun pickAll(id: String, picked: Boolean) {
        store.change { dao.pickAll(id, picked) }
    }

    override suspend fun search(words: String): SongChoices = when (val answer = finder.ask(words)) {
        is SongFinder.Answer.Songs -> SongChoices(answer.songs.map { it.asFound() }.distinctBy { it.ref })
        SongFinder.Answer.NoAnswer -> SongChoices(problem = ImportStop.NO_ANSWER)
        SongFinder.Answer.NoSource -> SongChoices(problem = ImportStop.NO_SOURCE)
    }

    override suspend fun choose(id: String, position: Int, song: FoundSong) {
        store.change {
            val row = dao.song(id, position)?.toDomain() ?: return@change
            val others = (listOfNotNull(row.match) + row.choices).distinctBy { it.ref }.filter { it.ref != song.ref }
            dao.setChosen(id, position, song.key, song.artworkUrl, checkNotNull(listOf(song).toKept()), others.take(SongFinder.MOST_CHOICES).toKept())
        }
    }

    override suspend fun discard(id: String) {
        val running = synchronized(this) { job.takeIf { mutableWork.value.import == id && mutableWork.value.task == FileTask.LOOKING } }
        running?.cancelAndJoin()
        store.change { dao.delete(id) }
    }

    override fun clear() = mutableWork.update { if (it.task == null) FileWork() else it }

    /** One thing at a time. A newer one stops the one before, except a playlist being saved: that ends first. */
    @Synchronized
    private fun begin(work: FileWork, run: suspend () -> ImportStop?) {
        val before = job
        val saving = mutableWork.value.task == FileTask.SAVING
        if (saving && work == mutableWork.value) return
        job = scope.launch(io) {
            if (saving) before?.join() else before?.cancelAndJoin()
            mutableWork.value = work
            var problem: ImportStop? = null
            try {
                problem = run()
            } catch (e: android.database.SQLException) {
                Log.w(TAG, "An import couldn't be read (${e::class.simpleName})")
                problem = ImportStop.NOT_SAVED
            } finally {
                mutableWork.value = FileWork(import = work.import, problem = problem)
            }
        }
    }

    /** Until no ticked song waits, or something is in the way. */
    private suspend fun lookFor(id: String): ImportStop? {
        if (store.change { dao.setStage(id, FileStage.LOOKING.name) } !is AppResult.Success) return ImportStop.NOT_SAVED
        var last = -1
        while (true) {
            val next = dao.inState(id, listOf(FileSongState.WAITING.name), picked = true, limit = 1).firstOrNull() ?: return null
            // It still waits: what was found wasn't kept after all, and would be looked for again for ever.
            if (next.position == last) return ImportStop.NOT_SAVED
            last = next.position
            val finding = findOrAskAgain(WantedSong(next.title, next.artist.ifBlank { null }, next.album))
            val kept = when (finding) {
                Finding.NoAnswer -> return ImportStop.NO_ANSWER
                Finding.NoSource -> return ImportStop.NO_SOURCE
                Finding.NotThere -> keep(next, FileSongState.NOT_FOUND)
                is Finding.Unsure -> keep(next, FileSongState.CHECK, choices = finding.choices)
                is Finding.Found -> keep(next, FileSongState.MATCHED, finding.song, finding.others)
            }
            if (!kept) return ImportStop.NOT_SAVED
            delay(pause)
        }
    }

    /** One answer lost on the way isn't the end of a long playlist. */
    private suspend fun findOrAskAgain(wanted: WantedSong): Finding {
        val first = finder.find(wanted)
        if (first != Finding.NoAnswer) return first
        delay(pause * 2)
        return finder.find(wanted)
    }

    private suspend fun keep(row: PlaylistImportSongEntity, state: FileSongState, song: FoundSong? = null, choices: List<FoundSong> = emptyList()): Boolean =
        store.change {
            dao.setFound(row.importId, row.position, state.name, song?.key, song?.artworkUrl, listOfNotNull(song).toKept(), choices.toKept())
        } is AppResult.Success

    private suspend fun makePlaylist(id: String): Boolean = store.change {
        val import = dao.find(id)?.takeIf { it.fileStage != FileStage.DONE } ?: return@change
        val now = store.now()
        val playlist = UUID.randomUUID().toString()
        playlists.insert(PlaylistEntity(playlist, import.name, createdAt = now, updatedAt = now))
        val placed = HashSet<String>()
        val rows = dao.inState(id, listOf(FileSongState.MATCHED.name), picked = true, limit = Int.MAX_VALUE)
        rows.chunked(CHUNK).forEach { part ->
            val songs = part.mapNotNull { it.found.toFound().firstOrNull() }
            val ids = identity.songIdsFor(songs.map { it.ref }.distinct())
            val places = songs.mapNotNull { song ->
                val songId = ids.getValue(song.ref)
                if (!placed.add(songId.value)) return@mapNotNull null
                store.saveSong(SongDetails(songId, song.title, song.artist, song.album, song.artworkUrl, song.duration))
                PlaylistSongEntity(playlist, songId.value, position = placed.size - 1, addedAt = now)
            }
            playlists.insert(places)
        }
        dao.setAdded(id)
        dao.setPlaylist(id, playlist)
        dao.setStage(id, FileStage.DONE.name)
    } is AppResult.Success

    private val PlaylistImportEntity.fileStage: FileStage
        get() = FileStage.entries.firstOrNull { it.name == stage } ?: FileStage.READ

    private fun FileFilter.rows(): Pair<List<FileSongState>, Boolean?> = when (this) {
        FileFilter.ALL -> FileSongState.entries to null
        FileFilter.CHECK -> listOf(FileSongState.CHECK) to true
        FileFilter.NOT_FOUND -> listOf(FileSongState.NOT_FOUND, FileSongState.LOCAL) to true
        FileFilter.NOT_ADDED -> FileSongState.entries - listOf(FileSongState.ADDED, FileSongState.REPEAT) to null
    }

    private fun FileCounts.toDomain() =
        FileSongs(total, waiting, matched, ready, toCheck, notFound, leftOut, local, episodes, unnamed, repeats, added)

    private fun PlaylistImportSongEntity.toDomain() = FileTrack(
        position = position,
        title = title,
        artist = artist.ifBlank { null },
        album = album,
        state = FileSongState.entries.firstOrNull { it.name == state } ?: FileSongState.NOT_FOUND,
        picked = picked,
        match = found.toFound().firstOrNull(),
        choices = choices.toFound(),
    )

    private fun List<SpotifyEntry>.toRows(import: String) = mapIndexed { index, entry ->
        PlaylistImportSongEntity(
            importId = import,
            position = index,
            title = entry.title,
            artist = entry.artist.orEmpty(),
            album = entry.album,
            state = entry.state.name,
            durationMs = entry.seconds?.seconds?.inWholeMilliseconds,
        )
    }

    internal companion object {
        const val TAG = "MelofyImport"
        const val CHUNK = 100

        /** SQLite takes no more values than this in one question. */
        const val MOST_KEPT = 900

        /** So a long playlist is not hundreds of searches at once. */
        val PAUSE = 1.seconds
    }
}
