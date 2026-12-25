package com.opentune.app.data.sync

import android.content.Context
import com.opentune.app.core.network.ConnectionReturns
import com.opentune.app.data.account.AccountTokens
import com.opentune.app.data.account.Reply
import com.opentune.app.data.library.LibraryTestDatabase
import com.opentune.app.data.library.ok
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.MelofyAccount
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.LibraryRestore
import com.opentune.app.domain.repository.RestoreProblem
import com.opentune.app.testing.FakeAccounts
import com.opentune.app.testing.InMemoryAppearance
import com.opentune.app.testing.InMemoryHistorySetting
import com.opentune.app.testing.InMemoryLibraryView
import com.opentune.app.testing.InMemoryLyricsSetting
import com.opentune.app.testing.InMemoryLyricsSources
import com.opentune.app.testing.InMemoryPlaybackSettings
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals

/** What goes wrong on the way to the cloud, and back. */
enum class Fault {
    NONE, BEFORE, AFTER, DENIED,

    /** Lost for now; a push arrives after a later question, behind newer ones. */
    LATE,
}

/** The connection of one phone. [next] says what becomes of each question. */
internal class Line(private val cloud: CloudLibrary) : CloudLibrary {
    var next: () -> Fault = { Fault.NONE }

    /** Whether the question now on its way sends something. */
    var pushing = false
        private set

    private val late = ArrayDeque<suspend () -> Unit>()

    private suspend fun <T> through(ask: suspend () -> Reply<T>): Reply<T> = when (next()) {
        Fault.LATE -> Reply.NoAnswer(sent = true).also { late += { ask() } }
        Fault.NONE -> ask().also { late.removeFirstOrNull()?.invoke() }
        Fault.BEFORE -> Reply.NoAnswer(sent = false)
        Fault.AFTER -> ask().let { Reply.NoAnswer(sent = true) } // it arrived; only the answer is lost
        Fault.DENIED -> Reply.Denied(503, null)
    }

    override suspend fun push(token: String, phone: String, turn: Long, changes: List<CloudChange>) = also { pushing = true }.through { cloud.push(token, phone, turn, changes) }
    override suspend fun pull(token: String, phone: String, after: Long, most: Int) = also { pushing = false }.through { cloud.pull(token, phone, after, most) }
    override suspend fun settings(token: String, phone: String, changes: List<CloudChoice>) = also { pushing = true }.through { cloud.settings(token, phone, changes) }
    override suspend fun history(token: String, phone: String, known: Long, forget: List<CloudForgotten>, plays: List<CloudPlays>) =
        also { pushing = true }.through { cloud.history(token, phone, known, forget, plays) }
}

/** A phone: the real database, repositories, outbox and synchronising. Only the account and the connection are made up. */
internal class SyncPhone(context: Context, cloud: CloudLibrary, user: String? = "sam", now: Long = 1_000_000, file: String? = null) {
    val library = LibraryTestDatabase(context, file).also { it.now = now }
    val database = library.database
    val line = Line(cloud)
    val accounts = FakeAccounts(AccountState.SignedOut())
    val connected = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sync = SyncLibrary(library.store, SyncMerger(database))
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val restored = object : LibraryRestore {
        override val checked = MutableStateFlow(true)
        override val problem = flowOf<RestoreProblem?>(null)
        override fun start() = Unit
        override suspend fun problemTold() = Unit
    }
    val appearance = InMemoryAppearance()
    val playback = InMemoryPlaybackSettings()
    val lyrics = InMemoryLyricsSetting()
    val lyricsSources = InMemoryLyricsSources()
    val view = InMemoryLibraryView()
    val remember = InMemoryHistorySetting()
    val settings = SettingsSync(SyncedSettings(appearance, playback, lyrics, lyricsSources, view), library.store)
    val syncer = LibrarySyncer(
        accounts, AccountTokens { owner, _ -> Reply.Given(owner) }, line, sync,
        settings, HistorySync(library.store, SyncMerger(database), remember), restored,
        ConnectionReturns { connected }, SyncPlanner { }, database, scope, Dispatchers.IO,
    )

    init {
        user?.let(::signIn)
    }

    fun signIn(user: String, email: String? = "$user@melofy.test") { accounts.state.value = AccountState.SignedIn(MelofyAccount(user, user, email), true) }
    fun signOut() { accounts.state.value = AccountState.SignedOut() }

    /** One run. False when it couldn't reach the cloud. */
    fun sync(): Boolean = runBlocking { syncer.runOnce() && waiting() == 0 }
    /** What the account that is signed in still has to be sent. */
    fun waiting() = rows("SELECT COUNT(*) FROM sync_change WHERE owner = (SELECT owner FROM sync_state)").single().toInt()

    /** The same song has another id on every phone. */
    fun song(key: String): SongDetails = runBlocking {
        val known = database.songIdentityDao().findSongId("test", key)
        val id = known ?: UUID.randomUUID().toString().also { database.songIdentityDao().insert(SongIdentityEntity(it, "test", key)) }
        SongDetails(SongId(id), "Song $key", "Artist of $key", duration = 4.minutes)
    }

    fun star(key: String) = runBlocking { library.favourites.add(song(key)).ok() }
    fun unstar(key: String) = runBlocking { library.favourites.remove(song(key).id).ok() }
    fun create(name: String, vararg keys: String): String = runBlocking {
        val id = library.playlists.create(name).ok()
        keys.forEach { library.playlists.add(id, song(it)).ok() }
        id.value
    }
    fun rename(id: String, name: String) = runBlocking { library.playlists.rename(PlaylistId(id), name).ok() }
    fun delete(id: String) = runBlocking { library.playlists.delete(PlaylistId(id)).ok() }
    fun add(id: String, key: String) = runBlocking { library.playlists.add(PlaylistId(id), song(key)).ok() }
    fun remove(id: String, key: String) = runBlocking { library.playlists.remove(PlaylistId(id), song(key).id).ok() }
    fun move(id: String, key: String, after: String?) = runBlocking { library.playlists.move(PlaylistId(id), song(key).id, after?.let { song(it).id }).ok() }

    /** Turns on what is kept beside the library; needs a first [sync]. */
    fun keep(settings: Boolean = false, history: Boolean = false) = runBlocking {
        val owner = database.syncDao().state()!!.owner!!
        database.extrasSyncDao().setSettingsOn(owner, settings)
        database.extrasSyncDao().setHistoryOn(owner, history)
    }

    fun play(key: String, times: Int = 1) = runBlocking { repeat(times) { library.now += 1_000; library.history.record(song(key)).ok() } }
    fun forget(key: String) = runBlocking { library.history.remove(song(key).id).ok() }
    fun clearPlays() = runBlocking { library.now += 1_000; library.history.clear().ok() }
    fun plays() = rows("SELECT i.external_id, play_count FROM play_history JOIN song_identity i USING (song_id) ORDER BY 1")
    fun switches() = rows("SELECT settings_on, history_on FROM sync_account JOIN sync_state USING (owner)")
    fun lastPlays() = rows("SELECT i.external_id, play_count, last_played_at FROM play_history JOIN song_identity i USING (song_id) ORDER BY 1")

    private fun rows(sql: String): List<String> = database.openHelper.writableDatabase.query(sql).use { c ->
        buildList { while (c.moveToNext()) add((0 until c.columnCount).joinToString("|") { c.getString(it).orEmpty() }) }
    }

    fun favourites() = rows("SELECT i.external_id, added_at FROM favourite JOIN song_identity i USING (song_id) ORDER BY 1")
    fun stars() = favourites().map { it.substringBefore('|') }
    fun playlists() = rows("SELECT playlist_id, name, created_at FROM playlist ORDER BY 1")
    fun names() = rows("SELECT name FROM playlist ORDER BY 1")
    fun songs(id: String) = rows("SELECT i.external_id FROM playlist_song JOIN song_identity i USING (song_id) WHERE playlist_id = '$id' ORDER BY position")
    fun titles() = rows("SELECT i.external_id, title, artist FROM song JOIN song_identity i USING (song_id) ORDER BY 1")

    /** The library in words that are the same on every phone. */
    fun everything(): String = "favourites ${favourites()}\n" + playlists().joinToString("\n") { "$it: ${songs(it.substringBefore('|'))}" }

    /** What must be true of the phone's own tables at any time. */
    fun checkSound() {
        rows("SELECT playlist_id, COUNT(*), MIN(position), MAX(position), COUNT(DISTINCT position) FROM playlist_song GROUP BY 1").forEach {
            val (id, count, first, last, different) = it.split('|')
            assertEquals("places in $id", listOf("0", "${count.toInt() - 1}", count), listOf(first, last, different))
        }
        assertEquals("no broken references", emptyList<String>(), rows("PRAGMA foreign_key_check"))
        assertEquals("the triggers are on again", listOf("0"), rows("SELECT applying FROM sync_state"))
        assertEquals("every change has its time", listOf("0"), rows("SELECT COUNT(*) FROM sync_change WHERE changed_at = 0"))
    }

    /** Waits for what still runs: a question to a closed database would end the whole test process. */
    fun close() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        database.close()
    }
}
