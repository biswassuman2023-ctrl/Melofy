package com.opentune.app.data.sync

import androidx.room.withTransaction
import com.opentune.app.data.account.Reply
import com.opentune.app.data.local.dao.UnsentPlays
import com.opentune.app.data.local.entity.PlayHistoryEntity
import com.opentune.app.data.local.entity.PlaySyncEntity
import com.opentune.app.data.repository.LibraryStore
import com.opentune.app.domain.repository.HistorySettingRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Keeps what was played the same on the phones where the user turned it on. Every phone says how
 * often *it* played a song, so nothing is counted twice, however often it is sent; the history here
 * shows the sum. What was taken out goes first, and takes nothing with it that was played later.
 *
 * While "Remember what I play" is off, nothing played is sent or fetched; clearing still is.
 */
internal class HistorySync @Inject constructor(
    private val store: LibraryStore,
    private val merger: SyncMerger,
    private val setting: HistorySettingRepository,
) {
    private val database = store.database
    private val dao = database.extrasSyncDao()
    private val history = database.playHistoryDao()
    private val songs = database.librarySongDao()

    private class Question(val known: Long?, val forget: List<Pair<String, Long>>, val forgotten: List<CloudForgotten>, val own: Map<String, UnsentPlays>, val plays: List<CloudPlays>)

    /** The last answer; anything but [Reply.Given] ends it for now. Null when the library here is another account's by now. */
    suspend fun sync(owner: String, ask: suspend (Long, List<CloudForgotten>, List<CloudPlays>) -> Reply<CloudHistory>): Reply<CloudHistory>? {
        while (true) {
            val remember = setting.rememberPlays.first()
            val question = question(owner, remember) ?: return null
            val reply = ask(question.known ?: 0, question.forgotten, question.plays)
            if (reply !is Reply.Given) return reply
            val more = take(owner, question, reply.value, remember) ?: return null
            if (!more) return reply
        }
    }

    private suspend fun question(owner: String, remember: Boolean): Question? = own(owner) { known ->
        val waiting = dao.forgotten(owner).filter { it.songId.isEmpty() || it.madeAt <= store.now() - TIME_FOR_UNDO }
        val forget = ArrayList<Pair<String, Long>>()
        val forgotten = ArrayList<CloudForgotten>()
        waiting.take(MOST).forEach {
            forget += it.songId to it.madeAt
            if (it.songId.isEmpty()) forgotten += CloudForgotten("", it.at)
            else database.syncDao().keyOf(it.songId)?.let { key -> forgotten += CloudForgotten(key, it.at) }
        }
        val own = HashMap<String, UnsentPlays>()
        // The first time, the phone only listens: what it holds may have been cleared in the account before.
        val plays = if (known == null || !remember) emptyList() else dao.unsentPlays(owner).mapNotNull { play ->
            val key = database.syncDao().keyOf(play.songId) ?: return@mapNotNull null
            val song = songs.find(play.songId)?.toCloud(key) ?: return@mapNotNull null
            own[play.songId] = play
            CloudPlays(song, play.own, play.lastPlayedAt)
        }
        Question(known, forget, forgotten, own, plays)
    }

    /** Whether to ask once more; null when this isn't [owner]'s library any more. */
    private suspend fun take(owner: String, asked: Question, answer: CloudHistory, remember: Boolean): Boolean? = own(owner) { _ ->
        asked.forget.forEach { (songId, madeAt) ->
            dao.forgetWasSent(owner, songId, madeAt)
            if (songId.isNotEmpty() && history.find(songId) == null) dao.forgetPlays(owner, songId)
        }
        if (answer.head < (asked.known ?: 0)) { // the cloud was set back: this phone's plays are offered again
            dao.forgetSent(owner)
            dao.setHistoryRev(owner, null)
            return@own true
        }
        // The first time, what the account once cleared is no reason to clear this phone.
        if (asked.known != null) (answer.forgotten - asked.forgotten.toSet()).forEach { clear(owner, it) }
        if (remember) {
            answer.rows.forEach { row -> take(owner, row) }
            if (!answer.behind) asked.own.forEach { (id, plays) -> dao.save((dao.plays(owner, id) ?: PlaySyncEntity(owner, id, ownAt = plays.lastPlayedAt)).copy(sent = plays.own)) }
            history.trim(PlayHistoryRepository.MAX_SONGS)
            dao.setHistoryRev(owner, answer.head)
        }
        songs.deleteUnused()
        remember && (answer.behind || asked.known == null) || asked.plays.size == MOST || asked.forget.size == MOST
    }

    private suspend fun take(owner: String, row: CloudPlays) {
        val id = merger.song(row.song, row.last, create = true) ?: return
        if (dao.forgotten(owner).any { (it.songId.isEmpty() || it.songId == id) && it.at >= row.last }) return
        val here = history.find(id)
        val known = if (here == null) null else dao.plays(owner, id) ?: PlaySyncEntity(owner, id, ownAt = here.lastPlayedAt)
        val new = PlayHistoryEntity(id, maxOf(here?.lastPlayedAt ?: 0, row.last), (here?.playCount ?: 0) - (known?.others ?: 0) + row.plays)
        if (new != here) history.save(new)
        dao.save((known ?: PlaySyncEntity(owner, id)).copy(others = row.plays))
    }

    /** Taken out on another phone. A song played since then stays, and counts from there. */
    private suspend fun clear(owner: String, gone: CloudForgotten) {
        val ids = if (gone.key.isEmpty()) dao.played() else listOfNotNull(merger.song(CloudSong(gone.key), gone.at, create = false))
        ids.forEach { id ->
            val play = history.find(id) ?: return@forEach
            val known = dao.plays(owner, id) ?: PlaySyncEntity(owner, id, ownAt = play.lastPlayedAt)
            dao.forgetPlays(owner, id)
            if (play.lastPlayedAt <= gone.at) return@forEach history.delete(id)
            val here = if (known.ownAt > gone.at) 1 else 0
            val others = if (known.others > 0 && (here == 0 || play.lastPlayedAt > known.ownAt)) 1 else 0 // the answer's rows say how many
            history.save(play.copy(playCount = maxOf(1, here + others)))
            dao.save(known.copy(others = maxOf(1, here + others) - here, sent = 0))
        }
    }

    private suspend fun <T> own(owner: String, block: suspend (Long?) -> T): T? = database.withTransaction {
        val account = database.syncDao().account(owner)
        if (database.syncDao().state()?.owner != owner || account?.historyOn != true) null else block(account.historyRev)
    }

    internal companion object {
        /** A song taken out can be put back while its message shows; until then only this phone knows. */
        val TIME_FOR_UNDO = 10.seconds.inWholeMilliseconds
        const val MOST = 500
    }
}
