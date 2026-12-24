package com.opentune.app.data.sync

import androidx.room.withTransaction
import com.opentune.app.data.local.entity.SongEntity
import com.opentune.app.data.local.entity.SyncAccountEntity
import com.opentune.app.data.local.entity.SyncChangeEntity
import com.opentune.app.data.local.entity.SyncInboxEntity
import com.opentune.app.data.local.entity.SyncRankEntity
import com.opentune.app.data.repository.LibraryStore
import com.opentune.app.domain.repository.AccountGone
import javax.inject.Inject
import javax.inject.Singleton

/** What the phone sends at once, and whose it is. */
internal class SyncBatch(val phone: String, val changes: List<CloudChange>, private val dropped: List<Long>) {
    val seqs: List<Long> get() = changes.map { it.seq } + dropped
}

/**
 * The phone's side of synchronising, in the phone's own database: whose library this is, what is
 * waiting to be sent, and what was fetched. Every function is one transaction: done or not begun.
 *
 * Each takes the account it works for and does nothing (false or null) when the library here has
 * meanwhile become another's, so an answer that comes late can't end up in the wrong library.
 */
@Singleton
class SyncLibrary @Inject internal constructor(private val store: LibraryStore, private val merger: SyncMerger) : AccountGone {

    private val database = store.database
    private val dao = database.syncDao()
    private val songs = database.librarySongDao()
    private val extras = database.extrasSyncDao()

    /** Whose library this is, and what this phone knows of it in the cloud. */
    internal suspend fun account(): SyncAccountEntity? = database.withTransaction { dao.state()?.owner?.let { dao.account(it) } }

    /**
     * Makes the library here that of [owner]. One that belongs to nobody yet becomes theirs and will
     * be merged. One of somebody else is set aside whole, with what it still had to send, and theirs
     * is taken up again.
     */
    suspend fun belongTo(owner: String, email: String?) = database.withTransaction {
        // The same person's account made anew: what was the old one's is the new one's.
        val former = email?.let { dao.ownerWithEmail(it, owner) }
        if (former != null) {
            val here = dao.state()?.owner == former
            letGo(former)
            dao.giveFavourites(former, owner)
            dao.givePlaylists(former, owner)
            dao.giveTracks(former, owner)
            extras.givePlays(former, owner)
            if (here) dao.setOwner(null)
        }
        val now = dao.state()?.owner
        if (now == owner) return@withTransaction
        applying {
            if (now != null) {
                dao.favouritesAside(now)
                dao.playlistsAside(now)
                dao.tracksAside(now)
                extras.playsAside(now)
                dao.emptyFavourites()
                dao.emptyPlaylists()
                database.playHistoryDao().clear()
                // The settings stay, but are nobody's choice for the next account: it says its own first.
                extras.forgetSettings(owner)
            }
            dao.favouritesBack(owner)
            dao.playlistsBack(owner)
            dao.tracksBack(owner)
            extras.playsBack(owner)
            dao.dropAsideFavourites(owner)
            dao.dropAsidePlaylists(owner)
            dao.dropAsideTracks(owner)
            extras.dropAsidePlays(owner)
            val known = dao.account(owner)
            if (known == null || now == null) {
                // What was here belongs to them from now on, and is offered to the cloud.
                dao.save(known?.copy(appliedRev = 0, pulledRev = 0, needsMerge = true) ?: SyncAccountEntity(owner, email))
                dao.forgetBases(owner)
                dao.clearInbox(owner)
            }
            dao.setOwner(owner)
        }
    }

    /** Whose a library that Android has just brought back is; it is merged when they sign in again. */
    internal suspend fun restoredFor(owner: String) = database.withTransaction {
        if (dao.state() == null || dao.state()?.owner != null) return@withTransaction
        if (dao.account(owner) == null) dao.save(SyncAccountEntity(owner, email = null))
        dao.setOwner(owner)
    }

    /** The account was deleted. The songs stay on the phone and belong to nobody again. */
    override suspend fun forget(owner: String) = database.withTransaction {
        letGo(owner)
        if (dao.state()?.owner == owner) dao.setOwner(null)
    }

    private suspend fun letGo(owner: String) {
        dao.forgetAccount(owner)
        dao.forgetChanges(owner)
        dao.forgetRanks(owner)
        dao.clearInbox(owner)
        extras.forgetPlays(owner)
        extras.dropForgotten(owner)
        extras.forgetSettings(owner)
    }

    /** The cloud knows less than this phone has seen of it, so it was set back: the two meet as if for the first time. */
    internal suspend fun startOver(owner: String): Boolean = own(owner) { account ->
        dao.clearInbox(owner)
        dao.forgetBases(owner)
        dao.save(account.copy(appliedRev = 0, pulledRev = 0, needsMerge = true))
    }

    /** Up to [size] changes, but none of [without]; null when nothing is waiting. */
    internal suspend fun batch(owner: String, size: Int, without: Set<Long> = emptySet()): SyncBatch? = database.withTransaction {
        val state = dao.state()?.takeIf { it.owner == owner } ?: return@withTransaction null
        dao.stamp(store.now())
        merger.settle(owner)
        val changes = dao.changes(owner, size + without.size).filterNot { it.seq in without }.take(size).ifEmpty { return@withTransaction null }
        val out = ArrayList<CloudChange>()
        val dropped = ArrayList<Long>()
        changes.forEach { change -> change.toCloud()?.let(out::add) ?: dropped.add(change.seq) }
        SyncBatch(state.phone, out, dropped)
    }

    /** What the change comes to by now; null when nothing is left of it to say. */
    private suspend fun SyncChangeEntity.toCloud(): CloudChange? {
        val change = CloudChange(kind, seq, changedAt, baseRev, isFirst, id = playlistId.ifEmpty { null })
        if (kind == PLAYLIST) {
            val playlist = database.playlistDao().find(playlistId) ?: return change.copy(deleted = true)
            return change.copy(name = playlist.name.fitting(200), created = playlist.createdAt)
        }
        val key = dao.keyOf(songId) ?: return null
        val added = if (kind == FAVOURITE) database.favouriteDao().find(songId)?.addedAt else dao.trackAddedAt(playlistId, songId)
        if (added == null) return if (kind == PLACE) null else change.copy(on = false, song = CloudSong(key))
        val rank = if (kind == FAVOURITE) null else dao.rank(owner, playlistId, songId) ?: return null
        if (kind == PLACE) return change.copy(rank = rank, song = CloudSong(key))
        val song = songs.find(songId) ?: return null
        return change.copy(
            on = true,
            added = added,
            rank = rank,
            song = song.toCloud(key),
        )
    }

    /** The number of the next push. The cloud ignores a push that arrives after one with a higher number. */
    internal suspend fun turn(): Long = database.withTransaction {
        dao.takeTurn()
        dao.state()?.turn ?: 0
    }

    /** The cloud has [batch]. What was changed again since then stays waiting; what it [lost] to is taken over. */
    internal suspend fun confirm(owner: String, batch: SyncBatch, lost: List<CloudRow>): Boolean = own(owner) { account ->
        batch.seqs.chunked(500).forEach { dao.deleteChanges(it) }
        if (lost.isEmpty()) return@own
        applying {
            merger.settle(owner)
            merger.apply(owner, lost, first = false)
            songs.deleteUnused()
        }
        dao.save(account.copy(lastStamp = maxOf(account.lastStamp, lost.maxOf { it.at })))
    }

    /** Keeps a page; with the last one, all that was fetched goes into the library together. */
    internal suspend fun take(owner: String, page: CloudPage): Boolean = own(owner) { account ->
        dao.stage(page.rows.map { SyncInboxEntity(owner, it.kind, it.id, it.song?.key.orEmpty(), syncJson.encodeToString(CloudRow.serializer(), it)) })
        val pulled = account.copy(pulledRev = page.next, lastStamp = maxOf(account.lastStamp, page.rows.maxOfOrNull { it.at } ?: 0))
        if (page.more) {
            dao.save(pulled)
            return@own
        }
        // What the user changed until now was made without seeing any of this.
        dao.stamp(store.now())
        val sameName = applying {
            val found = merger.meet(owner, first = account.needsMerge)
            songs.deleteUnused()
            found
        }
        dao.clearInbox(owner)
        dao.save(pulled.copy(appliedRev = page.next, needsMerge = false, sameName = if (account.needsMerge) sameName else account.sameName))
    }

    /** Nothing is waiting, and the cloud was asked just now. */
    internal suspend fun allSent(owner: String): Boolean = own(owner) { dao.save(it.copy(syncedAt = store.now())) }

    private suspend fun own(owner: String, block: suspend (SyncAccountEntity) -> Unit): Boolean = database.withTransaction {
        val account = dao.account(owner)
        if (dao.state()?.owner != owner || account == null) return@withTransaction false
        block(account)
        true
    }

    private suspend fun <T> applying(block: suspend () -> T): T {
        dao.setApplying(true)
        return block().also { dao.setApplying(false) }
    }
}

internal fun SongEntity.toCloud(key: String) = CloudSong(
    key = key,
    title = title.fitting(500),
    artist = artist?.fitting(500),
    album = album?.fitting(500),
    artwork = artworkUrl?.takeIf { it.length <= 2_000 },
    duration = durationMs?.takeIf { it > 0 },
    isrc = isrc?.takeIf { it.length <= 20 },
)

/** The cloud refuses text with a zero character, and longer text than this. */
private fun String.fitting(most: Int): String = replace("\u0000", "").let { if (it.length <= most) it else it.take(most - 1).trimEnd { c -> c.isHighSurrogate() } }.ifBlank { "?" }
