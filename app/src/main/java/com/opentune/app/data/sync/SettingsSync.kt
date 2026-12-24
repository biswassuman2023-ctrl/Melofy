package com.opentune.app.data.sync

import androidx.room.withTransaction
import com.opentune.app.data.account.Reply
import com.opentune.app.data.local.entity.SettingSyncEntity
import com.opentune.app.data.repository.LibraryStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/**
 * Keeps [SyncedSettings] the same on the phones where the user turned it on. Each setting stands
 * alone. When a phone joins, the account's choices hold and only what it has none of is offered;
 * later, a choice made here waits until the cloud has it, and of two made apart the later holds.
 */
internal class SettingsSync @Inject constructor(private val settings: SyncedSettings, private val store: LibraryStore) {

    private val database = store.database
    private val dao = database.extrasSyncDao()

    /** Taking over a choice and noticing one must not meet half way. */
    private val turn = Mutex()

    /** Notes each choice the user makes; says true when one waits to be sent. */
    fun watch(): Flow<Boolean> = settings.values.distinctUntilChanged().map { _ -> turn.withLock { note() } }

    /** What differs from what the cloud last had was chosen here. */
    private suspend fun note(): Boolean {
        val now = settings.values.first()
        return database.withTransaction {
            val owner = database.syncDao().state()?.owner ?: return@withTransaction false
            if (database.syncDao().account(owner)?.settingsOn != true) return@withTransaction false
            dao.settings(owner).count { known ->
                val value = now[known.name] ?: return@count false
                val changed = value != known.value
                if (changed && known.changedAt == null) dao.save(known.copy(changedAt = store.now()))
                if (!changed && known.changedAt != null) dao.save(known.copy(changedAt = null))
                changed
            } > 0
        }
    }

    /** The last answer; null when the library here is another account's by now, or it was turned off. */
    suspend fun sync(owner: String, ask: suspend (List<CloudChoice>) -> Reply<CloudSettings>): Reply<CloudSettings>? {
        repeat(ROUNDS) { round ->
            val changes = turn.withLock {
                note()
                val now = settings.values.first()
                own(owner) {
                    val known = dao.settings(owner).associateBy { it.name }
                    // The first time nothing is offered before the account's own choices were seen.
                    if (known.isEmpty() && round == 0) emptyList() else now.mapNotNull { (name, value) ->
                        val old = known[name] ?: return@mapNotNull CloudChoice(name, value, store.now(), 0)
                        old.changedAt?.let { CloudChoice(name, value, it, old.stamp) }
                    }
                }
            } ?: return null
            val reply = ask(changes)
            if (reply !is Reply.Given) return reply
            val more = turn.withLock { take(owner, changes, reply.value.settings) } ?: return null
            if (!more) return reply
        }
        return Reply.Given(CloudSettings()) // Changed faster than it was sent; the newest change asks again.
    }

    private suspend fun take(owner: String, sent: List<CloudChoice>, cloud: List<CloudSetting>): Boolean? {
        if (own(owner) { } == null) return null
        val known = dao.settings(owner).associateBy { it.name }
        val asked = sent.associateBy { it.name }
        val before = settings.values.first()
        cloud.forEach { theirs ->
            val here = before[theirs.name] ?: return@forEach // a setting of another version
            val old = known[theirs.name]
            // Chosen again while the question was on its way: that choice still waits, now knowing this one.
            val again = old != null && here != (asked[theirs.name]?.value ?: old.value)
            if (!again && here != theirs.value) settings.set(theirs.name, theirs.value)
            val now = settings.values.first()[theirs.name] ?: return@forEach
            // A value this version doesn't know isn't taken over, nor is ours sent instead of it.
            val value = if (again) theirs.value else now
            dao.save(SettingSyncEntity(owner, theirs.name, value, theirs.stamp, changedAt = if (again && now != value) store.now() else null))
        }
        // What the account has none of, because it is new there or was set back, is offered next.
        val missing = before.keys - cloud.map { it.name }.toSet()
        missing.filter { it in known }.forEach { dao.forgetSetting(owner, it) }
        return missing.any { it !in asked } || note()
    }

    private suspend fun <T : Any> own(owner: String, block: suspend () -> T): T? = database.withTransaction {
        if (database.syncDao().state()?.owner != owner || database.syncDao().account(owner)?.settingsOn != true) null else block()
    }

    private companion object {
        const val ROUNDS = 4
    }
}
