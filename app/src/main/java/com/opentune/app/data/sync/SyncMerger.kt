package com.opentune.app.data.sync

import com.opentune.app.data.local.dao.KeyedPlace
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.FavouriteEntity
import com.opentune.app.data.local.entity.PlaylistEntity
import com.opentune.app.data.local.entity.PlaylistSongEntity
import com.opentune.app.data.local.entity.SongEntity
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.data.local.entity.SyncChangeEntity
import com.opentune.app.data.local.entity.SyncInboxEntity
import com.opentune.app.data.local.entity.SyncRankEntity
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.UserPlaylist
import java.util.UUID
import javax.inject.Inject

/**
 * Puts what came from the cloud into the library. One rule keeps the user's changes safe: a thing
 * that is still waiting to be sent is never touched. When it is sent, the cloud decides between the
 * two, and answers with its own row if that one holds.
 *
 * Only inside a transaction of [SyncLibrary] with the triggers standing still.
 */
internal class SyncMerger @Inject constructor(private val database: OpenTuneDatabase) {

    private val dao = database.syncDao()
    private val songs = database.librarySongDao()
    private val identity = database.songIdentityDao()
    private val favourites = database.favouriteDao()
    private val playlists = database.playlistDao()

    /** Turns "the order of this playlist changed" into the places of the songs that really moved. */
    suspend fun settle(owner: String) {
        dao.orders(owner).forEach { order ->
            if (playlists.find(order.playlistId) != null) settle(owner, order)
            dao.deleteChanges(listOf(order.seq))
        }
    }

    private suspend fun settle(owner: String, order: SyncChangeEntity) {
        val places = dao.places(order.playlistId)
        val ids = places.associate { it.key to it.songId }
        val ranks = dao.ranks(owner, order.playlistId).associate { it.songId to it.rank }
        val moved = Ranks.settle(places.map { it.key }, places.mapNotNull { place -> ranks[place.songId]?.let { place.key to it } }.toMap())
        if (moved.isEmpty()) return
        dao.saveRanks(moved.map { (key, rank) -> SyncRankEntity(owner, order.playlistId, ids.getValue(key), rank) })
        val waiting = dao.changesOf(owner, order.playlistId).filter { it.kind == TRACK || it.kind == PLACE }.associateBy { it.songId to it.kind }
        val again = moved.keys.map { key ->
            val song = ids.getValue(key)
            // A song still to be added takes its place along. It gets a new number, because an earlier one may be on its way.
            val track = waiting[song to TRACK]
            track?.copy(seq = 0) ?: SyncChangeEntity(
                owner = owner, kind = PLACE, playlistId = order.playlistId, songId = song,
                changedAt = order.changedAt, baseRev = order.baseRev, isFirst = order.isFirst,
            )
        }
        again.mapNotNull { waiting[it.songId to it.kind]?.seq }.chunked(500).forEach { dao.deleteChanges(it) }
        dao.insert(again)
    }

    /**
     * Everything in the inbox. The [first] time, all that is here is offered to the cloud as well,
     * and what is the same on both sides is recognised. Returns how many playlists are now there
     * twice under one name, because their songs differ.
     */
    suspend fun meet(owner: String, first: Boolean): Int {
        if (first) {
            dao.offerPlaylists(owner)
            dao.offerFavourites(owner)
            dao.offerTracks(owner)
            dao.offerOrders(owner)
        }
        val rows = dao.inbox(owner, PLAYLIST).map { it.read() } + dao.inbox(owner, FAVOURITE).map { it.read() }
        val sameName = if (first) recognise(owner, rows.filter { it.kind == PLAYLIST && !it.deleted }) else 0
        val shared = if (first) rows.filter { it.kind == PLAYLIST && playlists.find(it.id) != null }.mapTo(HashSet()) { it.id } else emptySet<String>()
        // Their order is worked out with the cloud's, not before it.
        dao.orders(owner).filter { it.playlistId in shared }.chunked(500).forEach { part -> dao.deleteChanges(part.map { it.seq }) }
        settle(owner)
        applyRows(owner, rows, first)
        dao.inboxPlaylists(owner).forEach { id ->
            tracks(owner, id, dao.inboxTracks(owner, id).map { it.read() }, first && id in shared)
        }
        return sameName
    }

    /** Rows the cloud held against a change of ours. */
    suspend fun apply(owner: String, rows: List<CloudRow>, first: Boolean) {
        applyRows(owner, rows, first)
        rows.filter { it.kind == TRACK }.groupBy { it.id }.forEach { (id, tracks) -> tracks(owner, id, tracks, first) }
    }

    private suspend fun applyRows(owner: String, rows: List<CloudRow>, first: Boolean) {
        rows.filter { it.kind == PLAYLIST }.forEach { playlist(owner, it, first) }
        val waiting = dao.favouriteChanges(owner).associateBy { it.songId }
        rows.filter { it.kind == FAVOURITE }.forEach { row ->
            val id = row.song?.let { song(it, row.at, create = row.on) } ?: return@forEach
            val mine = waiting[id]
            if (mine != null && !(mine.isFirst && row.on)) return@forEach
            if (mine != null) dao.deleteChanges(listOf(mine.seq)) // a favourite on both sides
            if (row.on) {
                favourites.insert(FavouriteEntity(id, row.added ?: row.at))
                row.added?.let { dao.setFavouriteAddedAt(id, it) }
            } else {
                favourites.delete(id)
            }
        }
    }

    private suspend fun playlist(owner: String, row: CloudRow, first: Boolean) {
        val here = playlists.find(row.id)
        val waiting = dao.changesOf(owner, row.id)
        val mine = waiting.firstOrNull { it.kind == PLAYLIST }
        when {
            // Deleted here and not sent yet: the cloud will say whether that holds.
            here == null && mine != null -> Unit
            row.deleted -> if (here != null && waiting.isEmpty()) {
                dao.deletePlaylist(row.id)
                dao.deleteRanks(owner, row.id)
            }
            here == null -> {
                val name = UserPlaylist.validName(row.name.orEmpty()) ?: return
                playlists.insert(PlaylistEntity(row.id, name, row.created ?: row.at, row.at))
            }
            else -> {
                val name = UserPlaylist.validName(row.name.orEmpty()) ?: here.name
                val same = first && mine?.isFirst == true && name == here.name
                if (same) dao.deleteChanges(listOf(mine!!.seq))
                val new = here.copy(name = if (mine == null || same) name else here.name, createdAt = row.created ?: here.createdAt, updatedAt = maxOf(here.updatedAt, row.at))
                if (new != here) playlists.update(new)
            }
        }
    }

    /** One playlist's songs. When it is [shared], both sides had it before they first met here. */
    private suspend fun tracks(owner: String, playlist: String, rows: List<CloudRow>, shared: Boolean) {
        val here = playlists.find(playlist) ?: return
        val places = dao.places(playlist)
        val current = LinkedHashMap<String, Track>()
        places.forEach { current[it.songId] = Track(it.songId, it.key, it.addedAt) }
        val ranks = dao.ranks(owner, playlist).associateTo(HashMap()) { it.songId to it.rank }
        val waiting = dao.changesOf(owner, playlist).groupBy { it.songId }
        val done = ArrayList<Long>()
        val told = HashMap<String, String>()
        rows.forEach { row ->
            val cloud = row.song ?: return@forEach
            val id = song(cloud, row.at, create = row.on) ?: return@forEach
            val track = waiting[id]?.firstOrNull { it.kind == TRACK }
            val placed = waiting[id]?.any { it.kind == PLACE } == true
            when {
                track == null -> if (row.on) current[id] = Track(id, cloud.key, row.added ?: row.at) else current.remove(id)
                shared && track.isFirst && row.on && id in current -> { // in it on both sides
                    done += track.seq
                    current[id] = Track(id, cloud.key, row.added ?: row.at)
                }
                else -> return@forEach
            }
            if (!placed && row.rank != null) told[id] = row.rank
        }
        done.chunked(500).forEach { dao.deleteChanges(it) }
        ranks += told
        val order = if (shared) woven(current.values.toList(), told) else current.values.sortedWith(compareBy({ ranks[it.id].orEmpty() }, { it.key }))
        write(owner, playlist, places.associateBy { it.songId }, order, told)
        if (shared) nameNewPlaces(owner, playlist, order, ranks)
        val newest = rows.maxOf { it.at }
        if (newest > here.updatedAt) playlists.touch(playlist, newest)
    }

    private class Track(val id: String, val key: String, val addedAt: Long)

    /** The cloud's order, with each song that only this phone has after the one it stood after here. */
    private fun woven(here: List<Track>, told: Map<String, String>): List<Track> {
        val after = HashMap<String?, MutableList<Track>>()
        var before: String? = null
        here.forEach { track ->
            if (track.id in told) before = track.id else after.getOrPut(before) { ArrayList() } += track
        }
        val cloud = here.filter { it.id in told }.sortedWith(compareBy({ told.getValue(it.id) }, { it.key }))
        return after[null].orEmpty() + cloud.flatMap { listOf(it) + after[it.id].orEmpty() }
    }

    private suspend fun nameNewPlaces(owner: String, playlist: String, order: List<Track>, ranks: Map<String, String>) {
        val ids = order.associate { it.key to it.id }
        val moved = Ranks.settle(order.map { it.key }, order.mapNotNull { track -> ranks[track.id]?.let { track.key to it } }.toMap())
        dao.saveRanks(moved.map { (key, rank) -> SyncRankEntity(owner, playlist, ids.getValue(key), rank) })
    }

    private suspend fun write(owner: String, playlist: String, before: Map<String, KeyedPlace>, order: List<Track>, told: Map<String, String>) {
        val kept = order.mapTo(HashSet()) { it.id }
        before.keys.filterNot { it in kept }.forEach {
            playlists.deleteSong(playlist, it)
            dao.deleteRank(owner, playlist, it)
        }
        order.forEachIndexed { position, track ->
            val place = before[track.id] ?: return@forEachIndexed
            if (place.position != position) playlists.setPosition(playlist, track.id, position)
            if (place.addedAt != track.addedAt) dao.setTrackAddedAt(playlist, track.id, track.addedAt)
        }
        dao.insertTracks(order.mapIndexedNotNull { position, track -> if (track.id in before) null else PlaylistSongEntity(playlist, track.id, position, track.addedAt) })
        dao.saveRanks(order.mapNotNull { track -> told[track.id]?.let { SyncRankEntity(owner, playlist, track.id, it) } })
    }

    /**
     * A playlist here that was never synced, but has the name and exactly the songs of one in the
     * cloud, is that one: imported again after a reinstall, say. Any other of the same name is kept
     * beside it, because only the user can know.
     */
    private suspend fun recognise(owner: String, cloud: List<CloudRow>): Int {
        var differing = 0
        val taken = HashSet<String>()
        val byName = cloud.filter { playlists.find(it.id) == null }.groupBy { it.name.orEmpty().trim().lowercase() }
        playlists.all().filter { mine -> cloud.none { it.id == mine.playlistId } }.forEach { mine ->
            val namesakes = byName[mine.name.trim().lowercase()].orEmpty().filter { it.id !in taken }
            if (namesakes.isEmpty()) return@forEach
            val keys = dao.places(mine.playlistId).map { it.key }
            val same = namesakes.firstOrNull { row ->
                val tracks = dao.inboxTracks(owner, row.id).map { it.read() }.filter { it.on }
                tracks.sortedWith(compareBy({ it.rank.orEmpty() }, { it.song?.key.orEmpty() })).map { it.song?.key } == keys
            }
            if (same == null) {
                differing++
                return@forEach
            }
            taken += same.id
            dao.copyPlaylist(mine.playlistId, same.id)
            dao.moveTracks(mine.playlistId, same.id)
            dao.moveDownloads(DOWNLOADS_OF + mine.playlistId, DOWNLOADS_OF + same.id)
            dao.moveImports(mine.playlistId, same.id)
            dao.deletePlaylist(mine.playlistId)
            dao.deleteRanks(owner, mine.playlistId)
            dao.deleteChangesOf(owner, mine.playlistId)
        }
        // The ones that were recognised have the cloud's id now, and are offered like the others.
        dao.offerPlaylists(owner)
        dao.offerTracks(owner)
        return differing
    }

    /** The id the song has on this phone; a new one when it was never seen here and [create] says so. */
    suspend fun song(cloud: CloudSong, at: Long, create: Boolean): String? {
        val ref = cloud.ref() ?: return null
        val known = identity.findSongId(ref.providerId.value, ref.externalId)
        if (known == null && !create) return null
        val id = known ?: UUID.randomUUID().toString().also { identity.insert(SongIdentityEntity(it, ref.providerId.value, ref.externalId)) }
        if (create && songs.find(id) == null) {
            val title = cloud.title?.takeIf { it.isNotBlank() } ?: return null
            songs.save(SongEntity(id, title, cloud.artist, cloud.album, cloud.artwork, cloud.duration, cloud.isrc, at))
        }
        return id
    }

    private fun CloudSong.ref(): ProviderRef? = try {
        ProviderRef(ProviderId(key.substringBefore('/')), key.substringAfter('/', ""))
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun SyncInboxEntity.read() = syncJson.decodeFromString(CloudRow.serializer(), body)

    private companion object {
        /** As `RoomDownloadsRepository` names a kept playlist. */
        const val DOWNLOADS_OF = "playlist:"
    }
}
