package com.opentune.app.data.importing

import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.data.local.entity.PlaylistImportEntity
import com.opentune.app.data.local.entity.PlaylistImportSongEntity
import com.opentune.app.data.local.entity.PlaylistSongEntity
import com.opentune.app.data.repository.LibraryStore
import com.opentune.app.domain.model.CannotCheck
import com.opentune.app.domain.model.FileSongState
import com.opentune.app.domain.model.FileStage
import com.opentune.app.domain.model.LinkImport
import com.opentune.app.domain.model.LinkStage
import com.opentune.app.domain.model.LinkTrack
import com.opentune.app.domain.model.PlaylistChanges
import com.opentune.app.domain.model.PlaylistCheck
import com.opentune.app.domain.model.PlaylistChoice
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.PlaylistRefreshRepository
import com.opentune.app.domain.repository.SongIdentityRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.LinkedTrack
import com.opentune.app.provider.api.PlaylistLinkCapability
import com.opentune.app.provider.registry.ProviderRegistry
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Compares an imported playlist with its source. The rows of its import (`playlist_import_song`) say
 * what the source had the last time; the source is read again whole, into memory, and
 * [PlaylistMerge] tells the difference. A source that can't be read to its end gives no difference at
 * all, never a wrong one.
 *
 * A playlist from Spotify's file can't be read again, because Melofy has no way into Spotify
 * (CLAUDE.md §7.20). It is compared with the same playlist in a newer file, once that file was
 * chosen and its songs were looked for.
 */
@Singleton
internal class RoomPlaylistRefreshRepository @Inject constructor(
    private val store: LibraryStore,
    private val registry: ProviderRegistry,
    private val identity: SongIdentityRepository,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : PlaylistRefreshRepository {

    private val dao = store.database.playlistImportDao()
    private val playlists = store.database.playlistDao()

    /** Tests read long playlists without the wait. */
    internal var pause = PAUSE_BETWEEN_PAGES

    /** One song of the source, with the row it is kept as. */
    private class Entry(val id: String, val row: PlaylistImportSongEntity, val details: SongDetails)

    /** The last check, until it is applied or another one is made. */
    private class Checked(
        val token: String,
        val playlist: String,
        /** The import its rows belong to, and the newer file's import that takes its place. */
        val import: PlaylistImportEntity,
        val newer: PlaylistImportEntity?,
        val before: List<Entry>,
        val now: List<Entry>,
        /** Rows that can't be played there, kept so they are named. */
        val rest: List<PlaylistImportSongEntity>,
        /** Songs that only look gone. */
        val spared: Set<String>,
        val told: Int?,
    )

    @Volatile private var last: Checked? = null

    override fun isImported(id: PlaylistId): Flow<Boolean> =
        store.observe("playlist_import") { dao.importOf(id.value) != null }.map { it.getOrNull() == true }

    override suspend fun check(id: PlaylistId, onRead: (Int) -> Unit): PlaylistCheck = withContext(io) {
        val import = dao.importOf(id.value) ?: return@withContext PlaylistCheck.Cannot(CannotCheck.NOT_IMPORTED)
        if (import.source != null) checkLink(id, import, onRead) else checkFile(id, import)
    }

    private suspend fun checkLink(id: PlaylistId, import: PlaylistImportEntity, onRead: (Int) -> Unit): PlaylistCheck {
        val source = registry.enabledProvidersWith<PlaylistLinkCapability>().firstOrNull { (it as? CatalogProvider)?.id?.value == import.source }
            ?: return PlaylistCheck.Cannot(CannotCheck.NO_SOURCE)
        val tracks = ArrayList<LinkedTrack>()
        var next: String? = null
        var told: Int? = null
        do {
            val asked = next
            if (asked != null) delay(pause)
            val page = when (val answer = source.pageOrAskAgain(import.sourceId.orEmpty(), asked)) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> return PlaylistCheck.Cannot(
                    when (answer.error) {
                        AppError.NotFound -> CannotCheck.NOT_THERE
                        AppError.Network -> CannotCheck.OFFLINE
                        else -> CannotCheck.SOURCE_ERROR
                    },
                )
            }
            if (asked == null) told = (page.head ?: return PlaylistCheck.Cannot(CannotCheck.NOT_THERE)).songCount
            if (page.next != null && (page.next == asked || page.tracks.isEmpty())) return PlaylistCheck.Cannot(CannotCheck.SOURCE_ERROR)
            tracks += page.tracks
            next = page.next
            onRead(tracks.size)
        } while (next != null && tracks.size < LinkImport.MOST_SONGS)
        val rows = tracks.take(LinkImport.MOST_SONGS).toRows(import.importId, from = 0)
        val (playable, rest) = rows.partition { it.state == PlaylistImportSongEntity.WAITING }
        val old = allSongs(import.importId).filter { it.state == PlaylistImportSongEntity.WAITING }
        val provider = ProviderId(checkNotNull(import.source))
        return compare(id, import, null, old.linkEntries(provider), playable.linkEntries(provider), rest, told, cutShort = next != null)
    }

    private suspend fun checkFile(id: PlaylistId, import: PlaylistImportEntity): PlaylistCheck {
        val newer = dao.fromFiles().firstOrNull { it.name == import.name && it.createdAt >= import.createdAt && it.playlistId == null }
            ?: return PlaylistCheck.Cannot(CannotCheck.NEEDS_NEWER_FILE)
        val rows = allSongs(newer.importId)
        // Songs still to be looked for or decided would look as if they were gone.
        if (rows.any { it.picked && it.state == FileSongState.WAITING.name }) return PlaylistCheck.Cannot(CannotCheck.NEW_FILE_WAITS)
        val old = allSongs(import.importId).filter { it.state == FileSongState.ADDED.name }
        val (found, rest) = rows.partition { it.picked && it.state == FileSongState.MATCHED.name }
        return compare(id, import, newer, old.fileEntries(), found.fileEntries(), rest, rows.size, cutShort = false)
    }

    private suspend fun compare(
        id: PlaylistId,
        import: PlaylistImportEntity,
        newer: PlaylistImportEntity?,
        before: List<Entry>,
        now: List<Entry>,
        rest: List<PlaylistImportSongEntity>,
        told: Int?,
        cutShort: Boolean,
    ): PlaylistCheck {
        val merge = PlaylistMerge(before.ids(), now.ids(), here(id.value))
        val beforeById = before.associateBy { it.id }
        val nowById = now.associateBy { it.id }
        // Still listed, though it can't be played (or wasn't found) this time: that isn't gone.
        val listed = rest.mapTo(HashSet()) { it.words() }
        val (stillListed, gone) = merge.gone.partition { beforeById.getValue(it).row.words() in listed }
        val spared = if (cutShort) merge.gone else stillListed
        val checked = Checked(UUID.randomUUID().toString(), id.value, import, newer, before, now, rest, spared.toSet(), told)
        last = checked
        fun List<String>.named(from: Map<String, Entry>) = take(PlaylistChanges.NAMED).map { song ->
            from.getValue(song).details.let { LinkTrack(it.title, it.artist, it.artworkUrl) }
        }
        val shownGone = if (cutShort) emptyList() else gone
        return PlaylistCheck.Found(
            PlaylistChanges(
                token = checked.token,
                source = import.source?.let(registry::nameOf) ?: SPOTIFY,
                added = merge.added.named(nowById),
                addedCount = merge.added.size,
                gone = shownGone.named(beforeById),
                goneCount = shownGone.size,
                reordered = merge.reordered,
                ownOrder = merge.ownOrder,
                ownSongs = merge.own.size,
                takenOut = merge.takenOut.size,
                unavailable = stillListed.size,
                cutShort = cutShort,
            ),
        )
    }

    /** In the application's scope: leaving the page doesn't undo what was pressed. */
    override suspend fun apply(token: String, choice: PlaylistChoice): AppResult<Unit> {
        val checked = last?.takeIf { it.token == token } ?: return AppResult.Failure(AppError.NotFound)
        val result = scope.async(io) { store.change { write(checked, choice) } }.await()
        if (result is AppResult.Success && last === checked) last = null
        return result
    }

    private suspend fun write(checked: Checked, choice: PlaylistChoice) {
        val id = checked.playlist
        checkNotNull(playlists.find(id)) { "The playlist is gone" }
        val here = here(id)
        val merge = PlaylistMerge(checked.before.ids(), checked.now.ids(), here)
        val add = if (choice.add) merge.added.toSet() else emptySet()
        val remove = if (choice.remove) merge.gone.filter { it !in checked.spared }.toSet() else emptySet()
        val result = merge.result(add, remove, choice.reorder)
        val nowById = checked.now.associateBy { it.id }
        val time = store.now()

        remove.forEach { playlists.deleteSong(id, it) }
        add.forEach { store.saveSong(nowById.getValue(it).details) }
        val stands = here.withIndex().associate { it.value to it.index }
        result.forEachIndexed { index, song ->
            if (song in add) playlists.insert(listOf(PlaylistSongEntity(id, song, index, time))) else if (stands[song] != index) playlists.setPosition(id, song, index)
        }
        if (result != here) playlists.touch(id, time)
        remember(checked, merge.nextBefore(add, remove, choice.reorder), nowById)
    }

    /** What the next check compares with. */
    private suspend fun remember(checked: Checked, next: List<String>, nowById: Map<String, Entry>) {
        val newer = checked.newer
        if (newer != null) {
            // The newer file's import takes the old one's place, with the songs that were taken over.
            val known = next.toHashSet()
            checked.now.filter { it.id in known }.forEach { dao.setState(newer.importId, it.row.position, FileSongState.ADDED.name) }
            dao.setPlaylist(newer.importId, checked.playlist)
            dao.setStage(newer.importId, FileStage.DONE.name)
            dao.delete(checked.import.importId)
            return
        }
        val beforeById = checked.before.associateBy { it.id }
        val rows = next.map { (nowById[it] ?: beforeById.getValue(it)).row } + checked.rest
        dao.deleteSongs(checked.import.importId)
        rows.mapIndexed { index, row -> row.copy(position = index) }.chunked(CHUNK).forEach { dao.insert(it) }
        dao.setTotal(checked.import.importId, checked.told)
        dao.setNextPage(checked.import.importId, null)
        dao.setStage(checked.import.importId, LinkStage.DONE.name)
    }

    private suspend fun here(playlist: String): List<String> = playlists.places(playlist).map { it.songId }

    private suspend fun allSongs(import: String) = dao.songs(import, 0, Int.MAX_VALUE)

    private suspend fun List<PlaylistImportSongEntity>.linkEntries(provider: ProviderId): List<Entry> {
        val refs = associateWith { ProviderRef(provider, checkNotNull(it.externalId)) }
        val ids = ids(refs.values)
        return map { row ->
            val id = ids.getValue(refs.getValue(row))
            Entry(id.value, row, SongDetails(id, row.title, row.artist.ifBlank { null }, row.album, row.artworkUrl, row.durationMs?.milliseconds))
        }.distinctBy { it.id }
    }

    private suspend fun List<PlaylistImportSongEntity>.fileEntries(): List<Entry> {
        val songs = mapNotNull { row -> row.found.toFound().firstOrNull()?.let { row to it } }
        val ids = ids(songs.map { it.second.ref })
        return songs.map { (row, song) ->
            val id = ids.getValue(song.ref)
            Entry(id.value, row, SongDetails(id, song.title, song.artist, song.album, song.artworkUrl, song.duration))
        }.distinctBy { it.id }
    }

    private suspend fun ids(refs: Collection<ProviderRef>): Map<ProviderRef, SongId> =
        refs.distinct().chunked(CHUNK).fold(HashMap()) { all, part -> all.apply { putAll(identity.songIdsFor(part)) } }

    private fun List<Entry>.ids() = map { it.id }

    private fun PlaylistImportSongEntity.words() = title.trim().lowercase() to artist.trim().lowercase()

    private companion object {
        const val CHUNK = 100
        const val SPOTIFY = "Spotify"
    }
}
