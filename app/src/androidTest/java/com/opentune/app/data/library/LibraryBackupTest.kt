package com.opentune.app.data.library

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.data.backup.LibraryBackup
import com.opentune.app.data.backup.LibraryBackupFiles
import com.opentune.app.data.backup.LibraryTransfer
import com.opentune.app.data.sync.SyncLibrary
import com.opentune.app.data.sync.SyncMerger
import com.opentune.app.data.local.entity.SearchHistoryEntity
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.RestoreProblem
import com.opentune.app.playback.testing.ServiceTestHarness.waitUntil
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** [LibraryBackup] over real files and a real database. Each [start] is one run of the app. */
@RunWith(AndroidJUnit4::class)
class LibraryBackupTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val folder = File(context.cacheDir, "library-backup-test/${UUID.randomUUID()}")
    private val files = LibraryBackupFiles(File(folder, "backup/library.json"), File(folder, "no-backup/checked"))
    private var db = LibraryTestDatabase(context)
    private var scope = CoroutineScope(SupervisorJob())

    @After
    fun tearDown() {
        scope.cancel()
        db.database.close()
        folder.deleteRecursively()
    }

    @Test
    fun theFileHoldsTheLibraryAndNothingElse() = runBlocking {
        start()
        val kept = db.song("kept", "Kept song")
        db.favourites.add(kept).ok()
        db.playlists.create("Late", db.song("listed", "Listed song")).ok()
        db.history.record(kept).ok()
        db.history.record(db.song("heard", "Only heard")).ok()
        db.database.searchHistoryDao().upsert(SearchHistoryEntity("secret words", "Secret words", 5))
        awaitFile { "Kept song" in it && "Listed song" in it }
        val text = files.library.readText()
        assertTrue("\"provider\":\"test\",\"id\":\"ref-kept\"" in text)
        listOf("Only heard", "ref-heard", "heard", "ecret words", "play_count", "last_played", "opentune://", "http").forEach {
            assertFalse("\"$it\" must not be backed up", it in text)
        }
        assertEquals("nothing half-written is left", listOf("library.json"), files.library.parentFile!!.list()!!.toList())
    }

    @Test
    fun anEmptyLibraryWritesNoFileButAnEmptiedOneDoes() = runBlocking {
        start()
        Thread.sleep(AFTER_A_WRITE)
        assertFalse(files.library.exists())
        db.favourites.add(db.song("a")).ok()
        awaitFile { "Song a" in it }
        db.favourites.remove(SongId("a")).ok()
        awaitFile { "Song a" !in it }
    }

    @Test
    fun aLibraryBroughtBackIsImportedOnceWithItsOrderTimesAndRefs() = runBlocking {
        val json = libraryOfAnotherPhone()
        restoreFile(json)
        val backup = start()
        val favourites = db.favourites.favourites().first().ok()
        assertEquals(listOf("b", "a"), favourites.map { it.song.id.value })
        assertEquals(listOf(1_002L, 1_001L), favourites.map { it.addedAt.toEpochMilli() })
        assertEquals("ref-a", favourites.last().song.refs.single().externalId)
        assertEquals(0, favourites.sumOf { it.playCount })
        val playlist = db.playlists.playlists().first().ok().single()
        assertEquals("Late", playlist.name)
        assertEquals("cab", db.playlists.playlist(playlist.id).first().ok()!!.songs.joinToString("") { it.id.value })
        assertEquals(0, db.history.recentlyPlayed().first().ok().size)
        assertNull(backup.problem.first())

        // Taken out here, it must not come back with the next start.
        db.favourites.remove(SongId("a")).ok()
        restart()
        assertEquals(listOf("b"), db.favourites.favourites().first().ok().map { it.song.id.value })
    }

    @Test
    fun importingTwiceChangesNothing() = runBlocking {
        val json = libraryOfAnotherPhone()
        repeat(2) {
            files.marker.delete()
            restoreFile(json)
            restart()
        }
        assertEquals(2, db.favourites.favourites().first().ok().size)
        assertEquals(1, db.count("playlist"))
        assertEquals(3, db.count("playlist_song"))
        assertEquals(3, db.count("song"))
        assertEquals(3, db.count("song_identity"))
    }

    @Test
    fun aRefThatAlreadyHasAnIdHereKeepsIt() = runBlocking {
        db.database.songIdentityDao().insert(SongIdentityEntity("mine", "test", "ref-a"))
        restoreFile(libraryOfAnotherPhone())
        start()
        assertEquals(listOf("b", "mine"), db.favourites.favourites().first().ok().map { it.song.id.value })
        val playlist = db.playlists.playlists().first().ok().single()
        assertEquals(listOf("c", "mine", "b"), db.playlists.playlist(playlist.id).first().ok()!!.songs.map { it.id.value })
        assertEquals(3, db.count("song_identity"))
    }

    @Test
    fun aDamagedFileIsSetAsideAndToldUntilItHasBeenTold() = runBlocking {
        damagedFile("{\"format\":1,\"songs\":[{", RestoreProblem.DAMAGED)
    }

    @Test
    fun aNewerFileIsSetAsideToo() = runBlocking {
        damagedFile("{\"format\":99,\"songs\":{}}", RestoreProblem.NEWER)
    }

    private suspend fun damagedFile(text: String, problem: RestoreProblem) {
        restoreFile(text)
        assertEquals(problem, start().problem.first())
        assertEquals(text, File(files.library.parentFile, "library-set-aside-1.json").readText())
        assertFalse(files.library.exists())
        // Nobody saw it: the next start says it again, until it has been told.
        val again = restart()
        assertEquals(problem, again.problem.first())
        again.problemTold()
        assertNull(again.problem.first())
        assertNull(restart().problem.first())
        // And the library works on from there.
        db.favourites.add(db.song("a")).ok()
        awaitFile { "Song a" in it }
        assertEquals(text, File(files.library.parentFile, "library-set-aside-1.json").readText())
    }

    @Test
    fun anImportThatFailsLeavesTheFileForTheNextStart() = runBlocking {
        val json = libraryOfAnotherPhone()
        restoreFile(json)
        db.database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER refuse BEFORE INSERT ON playlist BEGIN SELECT RAISE(ABORT, 'refused'); END",
        )
        start()
        assertFalse(files.marker.exists())
        assertEquals("all or nothing", 0, db.count("favourite"))
        db.favourites.add(db.song("new")).ok()
        Thread.sleep(AFTER_A_WRITE)
        assertEquals("the only copy must stay", json, files.library.readText())
        db.database.openHelper.writableDatabase.execSQL("DROP TRIGGER refuse")
        restart()
        assertTrue(files.marker.exists())
        assertEquals(3, db.favourites.favourites().first().ok().size)
    }

    @Test
    fun songsThatCouldNeverPlayAreLeftOut() = runBlocking {
        restoreFile(
            """{"format":1,"songs":[{"id":"a","title":"Good","refs":[{"provider":"test","id":"1"}]},{"id":"b","title":"No refs"},""" +
                """{"id":"c","title":" ","refs":[{"provider":"test","id":"3"}]},{"id":"d","title":"Bad ref","refs":[{"provider":"NOT OK","id":"4"}]}],""" +
                """"favourites":[{"song":"a","added_at":1},{"song":"b","added_at":2},{"song":"c","added_at":3},{"song":"d","added_at":4},{"song":"e","added_at":5}],""" +
                """"playlists":[{"id":"p","name":"  ","created_at":1,"updated_at":1},{"id":"q","name":"Ok","created_at":1,"updated_at":1,""" +
                """"songs":[{"song":"b","added_at":1},{"song":"a","added_at":1},{"song":"a","added_at":2}]}]}""",
        )
        start()
        assertEquals(listOf("Good"), db.favourites.favourites().first().ok().map { it.song.title })
        assertEquals(listOf("Ok" to 1), db.playlists.playlists().first().ok().map { it.name to it.songCount })
    }

    /** What a phone with two favourites and one reordered playlist backs up. */
    private suspend fun libraryOfAnotherPhone(): String {
        val other = LibraryTestDatabase(context)
        val songs = listOf("a", "b", "c").map { other.song(it) }
        songs.take(2).forEach {
            other.now++
            other.favourites.add(it).ok()
        }
        val id = other.playlists.create("Late").ok()
        songs.forEach { other.playlists.add(id, it).ok() }
        other.playlists.move(id, SongId("c"), null).ok()
        other.history.record(songs[0]).ok()
        val scope = CoroutineScope(SupervisorJob())
        val there = LibraryBackupFiles(File(folder, "other/library.json"), File(folder, "other/checked"))
        LibraryBackup(other.database, LibraryTransfer(other.store), SyncLibrary(other.store, SyncMerger(other.database)), there, scope, Dispatchers.IO).start()
        assertTrue(waitUntil(WAIT) { there.library.exists() })
        scope.cancel()
        other.database.close()
        return there.library.readText()
    }

    /** As Android leaves it after an install: the file is there, the marker isn't. */
    private fun restoreFile(text: String) {
        files.library.parentFile!!.mkdirs()
        files.library.writeText(text)
    }

    /** Sam's phone was backed up. Whoever signs in after the reinstall, it stays Sam's. */
    @Test
    fun aRestoredLibraryStaysItsOwnersAndIsNeverGivenToAnother() {
        val sync = SyncLibrary(db.store, SyncMerger(db.database))
        restoreFile("""{"format":1,"playlists":[{"id":"p1","name":"Of Sam","created_at":1,"updated_at":1}],"owner":"sam"}""")
        val backup = start()
        runBlocking {
            backup.checked.first { it }
            assertEquals("sam", db.database.syncDao().state()?.owner)
            sync.belongTo("robin", "robin@melofy.test")
            assertEquals("Robin sees nothing of it", 0, db.count("playlist"))
            sync.belongTo("sam", "sam@melofy.test")
            assertEquals(1, db.count("playlist"))
            assertEquals("and it is compared with the account first", true, sync.account()?.needsMerge)
        }
    }

    private fun start(): LibraryBackup {
        val backup = LibraryBackup(db.database, LibraryTransfer(db.store), SyncLibrary(db.store, SyncMerger(db.database)), files, scope, Dispatchers.IO)
        backup.start()
        backup.start()
        assertTrue("the check must end", waitUntil(WAIT) { backup.checked.value })
        return backup
    }

    private fun restart(): LibraryBackup {
        scope.cancel()
        scope = CoroutineScope(SupervisorJob())
        return start()
    }

    private fun awaitFile(condition: (String) -> Boolean) = assertTrue(
        "file: ${files.library.takeIf { it.exists() }?.readText()}",
        waitUntil(WAIT) { files.library.exists() && condition(files.library.readText()) },
    )

    private companion object {
        const val WAIT = 10_000L
        const val AFTER_A_WRITE = 3_500L
    }
}
