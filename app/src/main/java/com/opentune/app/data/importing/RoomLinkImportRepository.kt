package com.opentune.app.data.importing

import android.util.Log
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.dao.LinkCounts
import com.opentune.app.data.local.entity.PlaylistEntity
import com.opentune.app.data.local.entity.PlaylistImportEntity
import com.opentune.app.data.local.entity.PlaylistImportSongEntity
import com.opentune.app.data.local.entity.PlaylistSongEntity
import com.opentune.app.data.repository.LibraryStore
import com.opentune.app.domain.model.LinkImport
import com.opentune.app.domain.model.LinkProblem
import com.opentune.app.domain.model.LinkSongs
import com.opentune.app.domain.model.LinkStage
import com.opentune.app.domain.model.LinkTask
import com.opentune.app.domain.model.LinkTrack
import com.opentune.app.domain.model.LinkWork
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.UserPlaylist
import com.opentune.app.domain.repository.LinkImportRepository
import com.opentune.app.domain.repository.SongIdentityRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.LinkReading
import com.opentune.app.provider.api.LinkedTrack
import com.opentune.app.provider.api.PlaylistLinkCapability
import com.opentune.app.provider.registry.ProviderRegistry
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Copies of linked playlists. The rows of an import wait in Room (`playlist_import`, with a source;
 * the ones from Spotify's file have none), so 5,000 songs are never in memory together, and a
 * page once read is never lost. [save] then makes the playlist in one transaction: all of it or none.
 */
@Singleton
internal class RoomLinkImportRepository @Inject constructor(
    private val store: LibraryStore,
    private val registry: ProviderRegistry,
    private val identity: SongIdentityRepository,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : LinkImportRepository {

    private val dao = store.database.playlistImportDao()
    private val playlists = store.database.playlistDao()
    private val mutableWork = MutableStateFlow(LinkWork())
    private var job: Job? = null

    /** Tests read long playlists without the wait. */
    internal var pause = PAUSE_BETWEEN_PAGES

    override val work: StateFlow<LinkWork> = mutableWork.asStateFlow()

    override val imports: Flow<AppResult<List<LinkImport>>> = store.observe("playlist_import", "playlist_import_song", "playlist") {
        val all = dao.linked()
        val made = all.mapNotNull { it.playlistId }.distinct().mapNotNull { playlists.find(it) }.associateBy { it.playlistId }
        all.map { import ->
            val earlier = all.firstNotNullOfOrNull { other ->
                made[other.playlistId]?.name.takeIf { other.importId != import.importId && other.sourceId == import.sourceId && other.source == import.source }
            }
            import.toDomain(dao.counts(import.importId), import.playlistId?.takeIf { it in made }, earlier)
        }
    }

    override fun open(text: String) = begin(LinkTask.OPENING) { openLink(text) }

    override fun goOn(id: String) = begin(LinkTask.READING) { read(id) }

    override fun save(id: String) = begin(LinkTask.SAVING) { makePlaylist(id) }

    override suspend fun discard(id: String) {
        val running = synchronized(this) { job.takeIf { mutableWork.value.task != LinkTask.SAVING } }
        running?.cancelAndJoin()
        store.change { dao.delete(id) }
    }

    @Synchronized
    override fun clear() {
        if (mutableWork.value.task == LinkTask.OPENING) job?.cancel()
        mutableWork.update { if (it.task == null) LinkWork() else it }
    }

    /** One thing at a time. A newer one stops the one before, except a playlist being saved: that ends first. */
    @Synchronized
    private fun begin(task: LinkTask, run: suspend () -> LinkWork) {
        val before = job
        val saving = mutableWork.value.task == LinkTask.SAVING
        if (saving && task == LinkTask.SAVING) return
        job = scope.launch(io) {
            if (saving) before?.join() else before?.cancelAndJoin()
            mutableWork.value = LinkWork(task)
            var ended = LinkWork()
            try {
                ended = run()
            } catch (e: android.database.SQLException) {
                Log.w(TAG, "An import couldn't be read (${e::class.simpleName})")
                ended = failed(LinkProblem.NOT_SAVED, task)
            } finally {
                mutableWork.value = ended
            }
        }
    }

    private suspend fun openLink(text: String): LinkWork {
        val sources = registry.enabledProvidersWith<PlaylistLinkCapability>()
        if (sources.isEmpty()) return failed(LinkProblem.NO_SOURCE, LinkTask.OPENING)
        val readings = sources.map { it to it.readLink(text) }
        val (source, reading) = readings.firstOrNull { it.second is LinkReading.Playlist } ?: readings.first()
        if (reading !is LinkReading.Playlist) return failed((reading as LinkReading.Refused).problem, LinkTask.OPENING)
        val provider = source as CatalogProvider
        dao.unfinished()?.takeIf { it.source == provider.id.value && it.sourceId == reading.id }?.let { return read(it.importId) }

        val page = when (val answer = source.pageOrAskAgain(reading.id, next = null)) {
            is AppResult.Failure -> return failed(answer.error.problem(), LinkTask.OPENING)
            is AppResult.Success -> answer.value
        }
        val head = page.head ?: return failed(LinkProblem.NOT_THERE, LinkTask.OPENING)
        val id = UUID.randomUUID().toString()
        val kept = store.change {
            dao.deleteUnfinished()
            dao.insert(
                PlaylistImportEntity(
                    importId = id,
                    name = head.title,
                    playlistId = null,
                    createdAt = store.now(),
                    source = provider.id.value,
                    sourceId = reading.id,
                    owner = head.owner,
                    artworkUrl = head.artworkUrl,
                    total = head.songCount,
                    nextPage = page.next,
                    stage = LinkStage.READING.name,
                ),
            )
            dao.insert(page.tracks.toRows(id, from = 0))
        }
        return if (kept is AppResult.Success) read(id) else failed(LinkProblem.NOT_SAVED, LinkTask.OPENING)
    }

    /** Page after page until the last one, each saved before the next is asked for. */
    private suspend fun read(id: String): LinkWork {
        mutableWork.value = LinkWork(LinkTask.READING)
        var startedAgain = false
        while (true) {
            val import = dao.find(id) ?: return LinkWork()
            if (import.stage != LinkStage.READING.name) return LinkWork()
            val next = import.nextPage
            val read = dao.counts(id).read
            if (next == null || read >= LinkImport.MOST_SONGS) {
                return if (keep { dao.setStage(id, LinkStage.READY.name) }) LinkWork() else failed(LinkProblem.NOT_SAVED, LinkTask.READING)
            }
            val source = sourceOf(import) ?: return failed(LinkProblem.NO_SOURCE, LinkTask.READING)
            delay(pause)
            when (val answer = source.pageOrAskAgain(import.sourceId.orEmpty(), next)) {
                is AppResult.Success -> {
                    val page = answer.value
                    // A page that leads nowhere new would be asked for again for ever.
                    if (page.next == next || (page.tracks.isEmpty() && page.next != null)) return failed(LinkProblem.SOURCE_ERROR, LinkTask.READING)
                    val kept = keep {
                        if (dao.find(id) != null) {
                            dao.insert(page.tracks.take(LinkImport.MOST_SONGS - read).toRows(id, from = read))
                            dao.setNextPage(id, page.next)
                        }
                    }
                    if (!kept) return failed(LinkProblem.NOT_SAVED, LinkTask.READING)
                }
                is AppResult.Failure -> {
                    // The way to the next page can grow old. Then the playlist is read from its start again, once.
                    if (answer.error == AppError.Network || startedAgain) return failed(answer.error.problem(), LinkTask.READING)
                    startedAgain = true
                    startAgain(import, source)?.let { return failed(it, LinkTask.READING) }
                }
            }
        }
    }

    /** What was read stays until the first page has come again. */
    private suspend fun startAgain(import: PlaylistImportEntity, source: PlaylistLinkCapability): LinkProblem? {
        val page = when (val answer = source.pageOrAskAgain(import.sourceId.orEmpty(), next = null)) {
            is AppResult.Failure -> return answer.error.problem()
            is AppResult.Success -> answer.value
        }
        val kept = keep {
            if (dao.find(import.importId) != null) {
                dao.deleteSongs(import.importId)
                dao.insert(page.tracks.toRows(import.importId, from = 0))
                dao.setNextPage(import.importId, page.next)
            }
        }
        return if (kept) null else LinkProblem.NOT_SAVED
    }

    private suspend fun makePlaylist(id: String): LinkWork {
        val saved = store.change {
            val import = dao.find(id)?.takeIf { it.stage != LinkStage.DONE.name } ?: return@change false
            val now = store.now()
            val playlist = UUID.randomUUID().toString()
            playlists.insert(PlaylistEntity(playlist, import.name.asPlaylistName(), createdAt = now, updatedAt = now))
            val placed = HashSet<String>()
            var from = 0
            while (true) {
                val rows = dao.songs(id, from, from + CHUNK).ifEmpty { break }
                val songs = rows.mapNotNull { row -> row.ref(import)?.let { it to row } }
                val ids = identity.songIdsFor(songs.map { it.first })
                val places = songs.mapNotNull { (ref, row) ->
                    val song = ids.getValue(ref)
                    if (!placed.add(song.value)) return@mapNotNull null
                    store.saveSong(SongDetails(song, row.title, row.artist.ifBlank { null }, row.album, row.artworkUrl, row.durationMs?.milliseconds))
                    PlaylistSongEntity(playlist, song.value, position = placed.size - 1, addedAt = now)
                }
                playlists.insert(places)
                from += CHUNK
                mutableWork.value = LinkWork(LinkTask.SAVING, saved = placed.size)
            }
            dao.setPlaylist(id, playlist)
            dao.setStage(id, LinkStage.DONE.name)
            true
        }
        return when (saved) {
            is AppResult.Failure -> failed(LinkProblem.NOT_SAVED, LinkTask.SAVING)
            is AppResult.Success -> LinkWork(finished = id.takeIf { saved.value })
        }
    }

    private suspend fun sourceOf(import: PlaylistImportEntity): PlaylistLinkCapability? =
        registry.enabledProvidersWith<PlaylistLinkCapability>().firstOrNull { (it as? CatalogProvider)?.id?.value == import.source }

    private suspend fun keep(change: suspend () -> Unit): Boolean = store.change(change) is AppResult.Success

    private suspend fun PlaylistImportEntity.toDomain(counts: LinkCounts, playlist: String?, earlier: String?): LinkImport {
        val stage = LinkStage.entries.firstOrNull { it.name == stage } ?: LinkStage.READING
        return LinkImport(
            id = importId,
            source = registry.nameOf(source),
            name = name,
            owner = owner,
            artworkUrl = artworkUrl,
            stage = stage,
            songs = LinkSongs(
                read = counts.read,
                available = counts.available,
                unavailable = counts.unavailable,
                repeats = counts.read - counts.unavailable - counts.available,
                told = total,
                cutShort = nextPage != null,
            ),
            first = if (stage == LinkStage.DONE) emptyList() else dao.songs(importId, 0, LinkImport.FIRST).map { it.toTrack() },
            missing = dao.unavailable(importId, LinkImport.NAMED).map { it.toTrack() },
            playlist = playlist?.let(::PlaylistId),
            earlier = earlier,
        )
    }

    private fun PlaylistImportSongEntity.toTrack() = LinkTrack(title, artist.ifBlank { null }, artworkUrl)

    private fun PlaylistImportSongEntity.ref(import: PlaylistImportEntity): ProviderRef? {
        if (state != PlaylistImportSongEntity.WAITING) return null
        return ProviderRef(ProviderId(import.source ?: return null), externalId ?: return null)
    }

    private fun failed(problem: LinkProblem, during: LinkTask) = LinkWork(problem = problem, during = during)

    private fun AppError.problem() = when (this) {
        AppError.NotFound -> LinkProblem.NOT_THERE
        AppError.Network -> LinkProblem.OFFLINE
        else -> LinkProblem.SOURCE_ERROR
    }

    /** Cut to the length a playlist's name may have, never through the middle of a letter. */
    private fun String.asPlaylistName(): String {
        val name = trim()
        return UserPlaylist.validName(name) ?: name.substring(0, name.offsetByCodePoints(0, UserPlaylist.MAX_NAME_LENGTH)).trim()
    }

    internal companion object {
        const val TAG = "MelofyImport"
        const val CHUNK = 100
    }
}

/** The rows a linked playlist waits as, from place [from] on. */
internal fun List<LinkedTrack>.toRows(import: String, from: Int) = mapIndexed { index, track ->
    PlaylistImportSongEntity(
        importId = import,
        position = from + index,
        title = track.title,
        artist = track.artist.orEmpty(),
        album = track.song?.album?.title,
        state = if (track.song == null) PlaylistImportSongEntity.UNAVAILABLE else PlaylistImportSongEntity.WAITING,
        externalId = track.song?.ref?.externalId,
        artworkUrl = track.artworkUrl,
        durationMs = track.song?.duration?.inWholeMilliseconds,
    )
}
