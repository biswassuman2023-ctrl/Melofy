package com.opentune.app.data.offline

import android.util.Log
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.core.network.ConnectionReturns
import com.opentune.app.core.network.NetworkMonitor
import com.opentune.app.data.local.entity.DownloadEntity
import com.opentune.app.data.local.entity.DownloadOwnerEntity
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.data.repository.LibraryStore
import com.opentune.app.data.repository.NotInLibrary
import com.opentune.app.data.repository.refsBySong
import com.opentune.app.data.repository.toSong
import com.opentune.app.domain.model.DownloadMark
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadProblem
import com.opentune.app.domain.model.DownloadProgress
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongDownload
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.OfflineSongs
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Sees to it that [DownloadRunner] runs when the phone and its connection allow it. */
fun interface DownloadScheduler {
    /** [now] is the user asking: a wait that is already planned gives way. */
    fun schedule(now: Boolean, onMobile: Boolean)
}

/**
 * Downloads, kept in Room beside the library they belong to. A row is made and dropped in the same
 * transaction as the reasons to keep it; the files follow ([sweep]), so a file without a row is
 * always rubbish.
 */
@Singleton
class RoomDownloadsRepository @Inject constructor(
    private val store: LibraryStore,
    private val registry: PlaybackProviderRegistry,
    private val runner: DownloadRunner,
    private val files: DownloadFiles,
    private val scheduler: DownloadScheduler,
    private val settings: PlaybackSettingsRepository,
    private val network: NetworkMonitor,
    connections: ConnectionReturns,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : DownloadsRepository, OfflineSongs {

    private val dao = store.database.downloadDao()
    private val started = AtomicBoolean(false)

    /** The sources that may give songs to keep, in the order they are asked. */
    private val sources: Flow<List<String>> = registry.providers
        .map { all -> all.filter { it.offline && it.setting.enabled }.map { it.id.value } }
        .distinctUntilChanged()

    override val available: Flow<Boolean> =
        combine(sources, store.observe("download") { dao.all().isNotEmpty() }) { sources, any -> sources.isNotEmpty() || any.getOrNull() == true }
            .distinctUntilChanged()

    override val progress: StateFlow<DownloadProgress?> = runner.progress

    override val waitsForWifi: Flow<Boolean> =
        combine(settings.settings.map { it.downloadOnMobile }, connections.watch().onStart { emit(Unit) }) { onMobile, _ -> !onMobile && network.isMetered() }
            .distinctUntilChanged()

    override fun downloads(): Flow<AppResult<List<SongDownload>>> = store.observe("download", "song", "song_identity") {
        val refs = dao.refs().refsBySong()
        dao.rows().mapNotNull { row ->
            val state = DownloadState.entries.find { it.name == row.download.state } ?: return@mapNotNull null
            val song = row.song.toSong(refs) ?: return@mapNotNull null
            SongDownload(song, state, DownloadProblem.entries.find { it.name == row.download.problem }, row.download.bytes)
        }
    }

    override fun mark(songId: SongId): Flow<DownloadMark> =
        combine(sources, store.observe("download", "song_identity") { dao.find(songId.value) to dao.refsOf(songId.value) }) { sources, read ->
            val (row, refs) = read.getOrNull() ?: return@combine DownloadMark.IMPOSSIBLE
            when (row?.state) {
                DownloadState.DONE.name -> DownloadMark.DONE
                DownloadState.WAITING.name -> DownloadMark.WAITING
                DownloadState.FAILED.name -> DownloadMark.FAILED
                else -> if (best(refs, sources) != null) DownloadMark.POSSIBLE else DownloadMark.IMPOSSIBLE
            }
        }.distinctUntilChanged()

    override fun list(owner: DownloadOwner): Flow<ListDownload> =
        combine(sources, store.observe("download", "download_owner", "song_identity", "favourite", "playlist_song") { read(owner) }) { sources, read ->
            read.getOrNull()?.toListDownload(sources) ?: ListDownload()
        }.distinctUntilChanged()

    override fun lists(): Flow<Map<DownloadOwner, ListDownload>> = combine(
        sources,
        store.observe("download", "download_owner", "song_identity", "favourite", "playlist_song") { dao.owners().mapNotNull(::ownerOf).associateWith { read(it) } },
    ) { sources, read -> read.getOrNull().orEmpty().mapValues { (_, list) -> list.toListDownload(sources) } }.distinctUntilChanged()

    private fun ReadList.toListDownload(sources: List<String>): ListDownload {
        val here = songs.count { it in done }
        return ListDownload(kept = kept, possible = here + songs.count { it !in done && best(refs[it].orEmpty(), sources) != null }, done = here)
    }

    private class ReadList(val songs: List<String>, val refs: Map<String, List<SongIdentityEntity>>, val done: Set<String>, val kept: Boolean)

    private suspend fun read(owner: DownloadOwner) = ReadList(
        songs = songsOf(owner),
        refs = refsOf(owner).groupBy { it.songId },
        done = dao.all().filter { it.state == DownloadState.DONE.name }.mapTo(mutableSetOf()) { it.songId },
        kept = owner.key in dao.owners(),
    )

    override suspend fun keep(song: SongDetails): AppResult<Unit> = changed(now = true) {
        store.saveSong(song)
        val wanted = want(song.id.value, DownloadOwner.Itself.key, sources.first(), dao.refsOf(song.id.value), store.now(), again = true)
        if (!wanted) throw NotInLibrary()
    }

    override suspend fun keep(owner: DownloadOwner): AppResult<Unit> = changed(now = true) { keepAll(owner, again = true) }

    override suspend fun remove(songId: SongId): AppResult<Unit> = changed {
        // A list that is kept goes on wanting the song, so it is remembered as one to leave out.
        dao.release(DownloadOwner.Itself.key, songId.value)
        dao.leaveOut(songId.value)
    }

    override suspend fun release(owner: DownloadOwner): AppResult<Unit> = changed { dao.release(owner.key) }

    override suspend fun removeAll(): AppResult<Unit> = changed { dao.releaseAll() }

    override fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            repair()
            launch {
                store.observe("favourite", "playlist_song", "playlist") { dao.owners() }.collect { owners ->
                    if (!owners.getOrNull().isNullOrEmpty()) changed { follow() }
                }
            }
            // A source that is connected again, or a connection that may be used now.
            combine(sources, settings.settings.map { it.downloadOnMobile }.distinctUntilChanged()) { _, _ -> }
                .collect { runIfNeeded(now = false) }
        }
    }

    override suspend fun file(songId: SongId): File? = withContext(io) {
        val row = runCatching { dao.find(songId.value) }.getOrNull()
        row?.fileName?.takeIf { row.state == DownloadState.DONE.name }?.let(files::finished)?.takeIf { it.length() > 0 }
    }

    /** Every song of a kept list that can be fetched, and nothing that has left the list. */
    private suspend fun keepAll(owner: DownloadOwner, again: Boolean) {
        val sources = sources.first()
        val refs = refsOf(owner).groupBy { it.songId }
        val songs = songsOf(owner)
        val owned = dao.ownedBy(owner.key).toSet()
        (owned - songs.toSet()).forEach { dao.release(owner.key, it) }
        val now = store.now()
        songs.forEachIndexed { index, id ->
            if (again || id !in owned) want(id, owner.key, sources, refs[id].orEmpty(), now + index, again)
        }
    }

    /** False when no source may give it. [again] also asks for one that failed or was left out. */
    private suspend fun want(
        id: String,
        owner: String,
        sources: List<String>,
        refs: List<SongIdentityEntity>,
        at: Long,
        again: Boolean,
    ): Boolean {
        val known = dao.find(id)
        if (known == null) {
            val ref = best(refs, sources) ?: return false
            dao.insert(DownloadEntity(id, ref.providerId, ref.externalId, DownloadState.WAITING.name, null, null, null, at))
        } else if (again && known.state in setOf(DownloadState.FAILED.name, LEFT_OUT)) {
            dao.askAgain(id, at)
        }
        dao.insert(DownloadOwnerEntity(owner, id))
        return true
    }

    private suspend fun follow() = dao.owners().mapNotNull(::ownerOf).forEach { keepAll(it, again = false) }

    /** One change of what is wanted, then the files and the runner catch up with it. */
    private suspend fun changed(now: Boolean = false, block: suspend () -> Unit): AppResult<Unit> {
        val result = store.change<Unit> {
            block()
            dao.deleteUnwanted()
        }
        if (result is AppResult.Success) {
            sweep()
            runIfNeeded(now)
        }
        return result
    }

    /** A finished file that is gone (its storage was cleared, say) is fetched again. */
    private suspend fun repair() {
        store.change {
            dao.all()
                .filter { row -> row.state == DownloadState.DONE.name && (row.fileName == null || files.finished(row.fileName).length() == 0L) }
                .forEach { dao.askAgain(it.songId, store.now()) }
        }
        sweep()
    }

    private suspend fun sweep() = withContext(io) {
        runner.filesLock.withLock {
            // Without knowing what is wanted, nothing is deleted.
            val rows = runCatching { dao.all() }.onFailure { Log.w(TAG, "Couldn't read the downloads", it) }.getOrNull() ?: return@withLock
            files.sweep(
                names = rows.mapNotNullTo(mutableSetOf()) { it.fileName },
                waiting = rows.filter { it.state == DownloadState.WAITING.name }.mapTo(mutableSetOf()) { it.songId },
            )
        }
    }

    private suspend fun runIfNeeded(now: Boolean) {
        val sources = sources.first()
        val waiting = runCatching { dao.waiting() }.getOrDefault(emptyList())
        if (waiting.none { it.providerId in sources } || runner.isRunning()) return
        scheduler.schedule(now, settings.settings.first().downloadOnMobile)
    }

    private fun best(refs: List<SongIdentityEntity>, sources: List<String>): SongIdentityEntity? =
        sources.firstNotNullOfOrNull { source -> refs.find { it.providerId == source } }

    private suspend fun songsOf(owner: DownloadOwner): List<String> = when (owner) {
        DownloadOwner.Itself -> dao.ownedBy(owner.key)
        DownloadOwner.Favourites -> dao.favouriteSongs()
        is DownloadOwner.Playlist -> dao.playlistSongs(owner.id.value)
    }

    private suspend fun refsOf(owner: DownloadOwner): List<SongIdentityEntity> = when (owner) {
        DownloadOwner.Itself -> dao.refs()
        DownloadOwner.Favourites -> dao.favouriteRefs()
        is DownloadOwner.Playlist -> dao.playlistRefs(owner.id.value)
    }

    private val DownloadOwner.key: String
        get() = when (this) {
            DownloadOwner.Itself -> "song"
            DownloadOwner.Favourites -> "favourites"
            is DownloadOwner.Playlist -> PLAYLIST + id.value
        }

    /** The lists only: a song kept for itself follows nothing. */
    private fun ownerOf(key: String): DownloadOwner? = when {
        key == DownloadOwner.Favourites.key -> DownloadOwner.Favourites
        key.startsWith(PLAYLIST) -> DownloadOwner.Playlist(PlaylistId(key.removePrefix(PLAYLIST)))
        else -> null
    }

    private companion object {
        const val TAG = "MelofyDownloads"
        const val PLAYLIST = "playlist:"

        /** A song of a kept list that the user took off the phone. */
        const val LEFT_OUT = "LEFT_OUT"
    }
}
