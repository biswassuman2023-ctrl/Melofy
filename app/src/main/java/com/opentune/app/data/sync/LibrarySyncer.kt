package com.opentune.app.data.sync

import android.util.Log
import androidx.room.withTransaction
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.network.ConnectionReturns
import com.opentune.app.data.account.AccountTokens
import com.opentune.app.data.account.Reply
import com.opentune.app.data.local.dao.ExtrasSyncDao
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.MelofyAccount
import com.opentune.app.domain.model.SyncExtras
import com.opentune.app.domain.model.SyncState
import com.opentune.app.domain.model.SyncStatus
import com.opentune.app.domain.repository.AccountRepository
import com.opentune.app.domain.repository.LibraryRestore
import com.opentune.app.domain.repository.LibrarySync
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Plans a run for when Melofy is closed and there is a connection. */
fun interface SyncPlanner {
    fun plan()
}

/**
 * Runs synchronising: when somebody signs in, 1.5 s after a change, when Melofy comes to the front,
 * when the connection returns, and when asked. One run at a time. A run that fails is tried again
 * five times, ever later ([RETRY_AFTER]), and then rests until one of those happens: it never loops for ever,
 * and what waits stays in the outbox.
 */
@Singleton
internal class LibrarySyncer @Inject constructor(
    private val accounts: AccountRepository,
    private val tokens: AccountTokens,
    private val cloud: CloudLibrary,
    private val library: SyncLibrary,
    private val settings: SettingsSync,
    private val history: HistorySync,
    private val restore: LibraryRestore,
    private val connection: ConnectionReturns,
    private val planner: SyncPlanner,
    private val database: OpenTuneDatabase,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : LibrarySync {

    private enum class Outcome { DONE, OFFLINE, LATER, OFF }

    private class Now(val state: SyncState, val refused: Int = 0)

    private val started = AtomicBoolean(false)
    private val asked = Channel<Unit>(Channel.CONFLATED)
    private val running = Mutex()
    private val now = MutableStateFlow(Now(SyncState.OFF))

    /** Changes the server refused one by one; not sent again before the user asks or Melofy starts anew. */
    private val refused = HashSet<Long>()
    private val sendRefused = AtomicBoolean(false)

    private val user = accounts.state.map { (it as? AccountState.SignedIn)?.account }.distinctUntilChanged { a, b -> a?.id == b?.id }

    override val status: StateFlow<SyncStatus> =
        combine(now, database.syncDao().overview(), database.syncDao().hasAside(), user) { now, seen, aside, user ->
            val mine = seen?.takeIf { it.owner == user?.id }
            when {
                user == null -> SyncStatus(othersAside = aside)
                mine == null -> SyncStatus(now.state.takeUnless { it == SyncState.OFF } ?: SyncState.RUNNING, othersAside = aside)
                else -> SyncStatus(
                    state = when {
                        now.refused > 0 && now.state != SyncState.RUNNING -> SyncState.PROBLEM
                        now.state == SyncState.SYNCED && mine.waiting > 0 || now.state == SyncState.OFF -> SyncState.WAITING
                        else -> now.state
                    },
                    waiting = mine.waiting,
                    lastSynced = mine.syncedAt?.let(Instant::ofEpochMilli),
                    sameName = mine.sameName,
                    refused = now.refused,
                    othersAside = aside,
                    extras = SyncExtras(mine.settingsOn, mine.historyOn),
                )
            }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), SyncStatus())

    override fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch(io) { work() }
        scope.launch(io) { user.collect { syncNow() } }
        scope.launch(io) {
            database.syncDao().newestChange().distinctUntilChanged().drop(1).collectLatest { newest ->
                if (newest == 0L) return@collectLatest
                if (accounts.state.value is AccountState.SignedIn) planner.plan() // in case Melofy is closed before it is sent
                delay(AFTER_CHANGE)
                syncNow()
            }
        }
        scope.launch(io) {
            settings.watch().collectLatest { waits ->
                if (!waits) return@collectLatest
                delay(AFTER_CHANGE)
                syncNow()
            }
        }
        scope.launch(io) {
            database.extrasSyncDao().newestPlay().distinctUntilChanged().drop(1).collectLatest { newest ->
                if (newest == null) return@collectLatest
                if (accounts.state.value is AccountState.SignedIn) planner.plan()
                delay(AFTER_PLAY)
                syncNow()
            }
        }
        scope.launch(io) { connection.watch().collect { syncNow() } }
    }

    override fun syncNow() {
        asked.trySend(Unit)
    }

    override fun tryAgain() {
        sendRefused.set(true)
        syncNow()
    }

    override fun keepSettings(on: Boolean) = keep { dao, owner ->
        dao.setSettingsOn(owner, on)
        // Turned on again, the phone joins as if for the first time: the account's choices hold.
        if (!on) dao.forgetSettings(owner)
    }

    override fun keepHistory(on: Boolean) = keep { dao, owner -> dao.setHistoryOn(owner, on) }

    private fun keep(change: suspend (ExtrasSyncDao, String) -> Unit) {
        val owner = (accounts.state.value as? AccountState.SignedIn)?.account?.id ?: return
        scope.launch(io) {
            database.withTransaction { change(database.extrasSyncDao(), owner) }
            syncNow()
        }
    }

    /**
     * One run for the job that Android starts; false when only the connection was missing, so that
     * the job waits for it. After a fault of the server, Melofy's next start tries again.
     */
    suspend fun runOnce(): Boolean = withContext(io) { run() != Outcome.OFFLINE }

    private suspend fun work() {
        while (true) {
            asked.receive()
            var failures = 0
            while (true) {
                val outcome = run()
                if (outcome == Outcome.DONE || outcome == Outcome.OFF) break
                val pause = RETRY_AFTER.getOrNull(failures++) ?: break
                // Asked meanwhile (a new connection, say): at once, and with all its tries again.
                if (withTimeoutOrNull(pause) { asked.receive() } != null) failures = 0
            }
        }
    }

    private suspend fun run(): Outcome = running.withLock {
        val account = (accounts.state.value as? AccountState.SignedIn)?.account
        if (account == null) {
            now.value = Now(SyncState.OFF)
            return Outcome.OFF
        }
        if (sendRefused.getAndSet(false)) refused.clear()
        now.value = Now(SyncState.RUNNING, refused.size)
        val outcome = try {
            restore.checked.first { it }
            sync(account)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Synchronising failed (${e::class.simpleName})")
            Outcome.LATER
        }
        now.value = Now(
            when (outcome) {
                Outcome.DONE -> SyncState.SYNCED
                Outcome.OFFLINE -> SyncState.OFFLINE
                Outcome.LATER -> SyncState.PROBLEM
                Outcome.OFF -> SyncState.OFF
            },
            refused.size,
        )
        outcome
    }

    private suspend fun sync(account: MelofyAccount): Outcome {
        library.belongTo(account.id, account.email)
        // The first time, what the cloud has is looked at before anything is sent.
        if (library.account()?.needsMerge == true) pull(account.id).let { if (it != Outcome.DONE) return it }
        repeat(ROUNDS) {
            push(account.id).let { if (it != Outcome.DONE) return it }
            pull(account.id).let { if (it != Outcome.DONE) return it }
            if (library.batch(account.id, 1, refused) == null) {
                return extras(account.id).also { if (it == Outcome.DONE) library.allSent(account.id) }
            }
        }
        return extras(account.id) // Changed faster than it was sent; the newest change asks for the next run.
    }

    /** What the user added to the library. The library went first, so trouble here never holds it up. */
    private suspend fun extras(owner: String): Outcome {
        val phone = database.syncDao().state()?.phone ?: return Outcome.OFF
        val account = library.account()?.takeIf { it.owner == owner } ?: return Outcome.OFF
        val settled = if (account.settingsOn) settings.sync(owner) { changes -> signed(owner) { cloud.settings(it, phone, changes) } } else null
        val played = if (account.historyOn) history.sync(owner) { known, forget, plays -> signed(owner) { cloud.history(it, phone, known, forget, plays) } } else null
        return listOfNotNull(settled, played).firstOrNull { it !is Reply.Given }?.outcome() ?: Outcome.DONE
    }

    private suspend fun push(owner: String): Outcome {
        var size = BATCH
        while (true) {
            val batch = library.batch(owner, size, refused) ?: return Outcome.DONE
            val reply = if (batch.changes.isEmpty()) Reply.Given(CloudAnswer()) else signed(owner) { cloud.push(it, batch.phone, library.turn(), batch.changes) }
            when {
                reply is Reply.Given -> {
                    if (!library.confirm(owner, batch, reply.value.lost)) return Outcome.OFF
                    size = (batch.changes.size.coerceAtLeast(1) * 2).coerceIn(size, BATCH)
                }
                reply is Reply.Denied && reply.code == TOOK_TOO_LONG && batch.changes.size > 1 -> size = batch.changes.size / 2
                reply is Reply.Denied && reply.status in ITS_OWN_FAULT -> {
                    // One of them can't be stored: it is looked for, so that the others still go.
                    if (batch.changes.size > 1) {
                        size = batch.changes.size / 2
                    } else {
                        Log.w(TAG, "The server refused a change (${batch.changes.single().kind}, ${reply.status}, ${reply.code})")
                        refused += batch.changes.single().seq
                    }
                }
                else -> return reply.outcome()
            }
        }
    }

    private suspend fun pull(owner: String): Outcome {
        while (true) {
            val known = library.account()?.takeIf { it.owner == owner } ?: return Outcome.OFF
            val phone = database.syncDao().state()?.phone ?: return Outcome.OFF
            val reply = signed(owner) { cloud.pull(it, phone, known.pulledRev, PAGE) }
            if (reply !is Reply.Given) return reply.outcome()
            val page = reply.value
            if (page.head < known.pulledRev) {
                if (!library.startOver(owner)) return Outcome.OFF
                continue
            }
            if (!library.take(owner, page)) return Outcome.OFF
            if (!page.more) return Outcome.DONE
        }
    }

    /** With this account's token, renewed once if the server says it has run out. */
    private suspend fun <T> signed(owner: String, ask: suspend (String) -> Reply<T>): Reply<T> {
        val first = when (val token = tokens.token(owner, renewed = false)) {
            is Reply.Given -> ask(token.value)
            is Reply.Denied -> return token
            is Reply.NoAnswer -> return token
        }
        if (first !is Reply.Denied || first.status != UNAUTHORISED) return first
        return when (val token = tokens.token(owner, renewed = true)) {
            is Reply.Given -> ask(token.value)
            is Reply.Denied -> token
            is Reply.NoAnswer -> token
        }
    }

    private fun Reply<*>.outcome(): Outcome = when (this) {
        is Reply.NoAnswer -> Outcome.OFFLINE
        else -> if (accounts.state.value is AccountState.SignedIn) Outcome.LATER else Outcome.OFF
    }

    internal companion object {
        const val TAG = "MelofySync"
        const val BATCH = 400
        const val PAGE = 1_000
        const val ROUNDS = 3
        const val UNAUTHORISED = 401

        /** Postgres stopped the request itself; nothing of it was kept. */
        const val TOOK_TOO_LONG = "57014"
        val ITS_OWN_FAULT = setOf(400, 409, 413, 422)
        val AFTER_CHANGE: Duration = 1.5.seconds

        /** Longer than the time to put a song back that was taken out of the history. */
        val AFTER_PLAY: Duration = 11.seconds
        val RETRY_AFTER = listOf(5.seconds, 20.seconds, 1.minutes, 5.minutes, 15.minutes)
    }
}
