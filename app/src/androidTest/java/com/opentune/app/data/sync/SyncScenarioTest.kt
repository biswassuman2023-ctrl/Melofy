package com.opentune.app.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.domain.model.SyncState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What two phones, and two people, may do to each other's libraries (the rules of CLAUDE.md §7.22). */
@RunWith(AndroidJUnit4::class)
class SyncScenarioTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var time = 1_800_000_000_000L
    private val cloud = FakeCloud { time }
    private val phones = ArrayList<SyncPhone>()

    private fun phone(user: String? = "sam") = SyncPhone(context, cloud, user, time).also { phones += it }

    /** Some time passes, for everybody. */
    private fun later(millis: Long = 60_000) {
        time += millis
        phones.forEach { it.library.now = time }
    }

    private fun syncAll(rounds: Int = 2) = repeat(rounds) { phones.forEach { later(1_000); assertTrue(it.sync()); it.checkSound() } }

    private fun assertSame() = phones.forEach { assertEquals(phones.first().everything(), it.everything()) }

    @After
    fun tearDown() = phones.forEach { it.close() }

    // The first time

    @Test
    fun aNewAccountIsGivenWhatIsOnThePhone() {
        val a = phone(user = null)
        a.star("s1")
        val p = a.create("Night Drive", "s1", "s2", "s3")
        a.move(p, "s3", null)
        val before = a.everything()
        a.signIn("sam")
        assertTrue(a.sync())
        assertEquals("nothing here changed", before, a.everything())
        val b = phone()
        assertTrue(b.sync())
        assertEquals(before, b.everything())
        assertEquals("names come along", listOf("s1|Song s1|Artist of s1", "s2|Song s2|Artist of s2", "s3|Song s3|Artist of s3"), b.titles())
    }

    @Test
    fun anEmptyAnswerNeverEmptiesThePhone() {
        val a = phone()
        a.star("s1")
        a.create("Mine", "s1", "s2")
        assertTrue(a.sync())
        val before = a.everything()
        cloud.delete("sam") // the project was set back
        later()
        a.sync()
        later()
        assertTrue(a.sync())
        assertEquals(before, a.everything())
        assertTrue("and the cloud has it again", cloud.has("sam"))
        val b = phone()
        b.sync()
        assertEquals(before, b.everything())
    }

    @Test
    fun aPhoneWithItsOwnLibraryAndAnAccountWithAnotherAreJoined() {
        val a = phone()
        a.star("s1"); a.star("s2")
        a.create("From A", "s1")
        a.sync()
        later()
        val b = phone(user = null)
        b.star("s2"); b.star("s3")
        b.create("From B", "s3", "s4")
        b.signIn("sam")
        syncAll()
        assertSame()
        assertEquals(listOf("s1", "s2", "s3"), a.stars())
        assertEquals(listOf("From A", "From B"), a.names())
    }

    @Test
    fun aPlaylistImportedAgainIsRecognisedAndOneThatDiffersIsKeptBesideIt() {
        val a = phone()
        a.create("Road", "s1", "s2", "s3")
        a.create("Same name", "s1")
        a.sync()
        later()
        val b = phone(user = null)
        b.create("Road", "s1", "s2", "s3")
        b.create("Same name", "s1", "s9")
        b.signIn("sam")
        syncAll()
        assertSame()
        assertEquals(listOf("Road", "Same name", "Same name"), a.names())
        assertEquals("the user is told of it", 1, runBlocking { b.sync.account()!!.sameName })
    }

    /** As after a reinstall whose playlists Android's backup brought back, with their ids but nothing else. */
    @Test
    fun anOldCopyOfAPlaylistKeepsTheAccountsOrderAndItsOwnSongs() {
        val a = phone()
        val p = a.create("Mix", "s1", "s2", "s3", "s4")
        a.sync()
        val b = phone(user = null)
        runBlocking {
            b.library.store.change {
                b.database.playlistDao().insert(com.opentune.app.data.local.entity.PlaylistEntity(p, "Mix", time, time))
            }
        }
        listOf("s1", "s2", "x1", "s3", "s4", "x2").forEach { b.add(p, it) }
        later()
        a.move(p, "s4", null)
        a.sync()
        b.signIn("sam")
        syncAll()
        assertSame()
        assertEquals(listOf("s4", "x2", "s1", "s2", "x1", "s3"), a.songs(p))
    }

    @Test
    fun anOldCopyDoesNotBringBackWhatWasDeletedSince() {
        val a = phone()
        val p = a.create("Old", "s1")
        a.star("s7")
        a.sync()
        val b = phone(user = null)
        runBlocking { b.library.store.change { b.database.playlistDao().insert(com.opentune.app.data.local.entity.PlaylistEntity(p, "Old", time, time)) } }
        b.star("s7")
        later()
        a.delete(p)
        a.unstar("s7")
        a.sync()
        b.signIn("sam")
        syncAll()
        assertSame()
        assertEquals(emptyList<String>(), b.names())
        assertEquals(emptyList<String>(), b.stars())
    }

    // Two phones

    private fun twoPhones(vararg songs: String): Triple<SyncPhone, SyncPhone, String> {
        val a = phone()
        val p = a.create("Mix", *songs)
        a.sync()
        val b = phone()
        b.sync()
        later()
        return Triple(a, b, p)
    }

    @Test
    fun everyKindOfChangeReachesTheOtherPhone() {
        val (a, b, p) = twoPhones("s1", "s2", "s3")
        val steps = listOf<() -> Unit>(
            { a.star("s1") }, { b.star("s2") }, { a.unstar("s2") }, { b.rename(p, "Renamed") }, { a.add(p, "s4") }, { b.remove(p, "s2") },
            { a.move(p, "s4", "s1") }, { b.create("Another", "s5", "s6") }, { a.delete(p) },
        )
        steps.forEachIndexed { i, step -> later(); step(); syncAll(); assertEquals("step $i", a.everything(), b.everything()) }
        assertEquals(listOf("Another"), a.names())
        assertEquals(listOf("s1"), b.stars())
    }

    @Test
    fun aNewNameAndANewSongDoNotDisturbEachOther() {
        val (a, b, p) = twoPhones("s1")
        a.rename(p, "Evening")
        b.add(p, "s2")
        syncAll()
        assertSame()
        assertEquals(listOf("Evening"), b.names())
        assertEquals(listOf("s1", "s2"), a.songs(p))
    }

    @Test
    fun songsMovedOnBothPhonesAreAllThereOnceInOneOrder() {
        val (a, b, p) = twoPhones("s1", "s2", "s3", "s4", "s5")
        a.move(p, "s5", null)
        b.move(p, "s1", "s4")
        syncAll()
        assertSame()
        assertEquals("both moves hold", listOf("s5", "s2", "s3", "s4", "s1"), a.songs(p))
        later()
        a.move(p, "s2", null)
        later()
        b.move(p, "s2", "s1")
        syncAll()
        assertSame()
        assertEquals("the same song: the later move", listOf("s5", "s3", "s4", "s1", "s2"), a.songs(p))
    }

    @Test
    fun aPlaylistChangedByOnePhoneIsNotDeletedByAnotherThatDidNotKnow() {
        for (deleterFirst in listOf(true, false)) {
            val (a, b, p) = twoPhones("s1", "s2")
            a.delete(p)
            later()
            b.add(p, "s3")
            if (deleterFirst) { a.sync(); b.sync() } else { b.sync(); a.sync() }
            syncAll()
            assertSame()
            assertEquals("deleter first: $deleterFirst", listOf("s1", "s2", "s3"), a.songs(p))
            // Having seen all of it, the same phone deletes it for good.
            later()
            a.delete(p)
            syncAll()
            assertSame()
            assertEquals(emptyList<String>(), b.names())
            phones.forEach { it.close() }
            phones.clear()
            cloud.delete("sam")
        }
    }

    @Test
    fun aFavouriteTakenAwayOfflineAndAddedElsewhereFollowsTheLaterOne() {
        val a = phone()
        val b = phone()
        a.star("s1")
        syncAll()
        later()
        a.unstar("s1") // offline
        later()
        b.unstar("s1"); later(); b.star("s1")
        b.sync()
        syncAll()
        assertSame()
        assertEquals("added later than taken away", listOf("s1"), a.stars())
        later()
        b.unstar("s1"); b.star("s1")
        later()
        a.unstar("s1")
        syncAll()
        assertSame()
        assertEquals(emptyList<String>(), b.stars())
    }

    @Test
    fun aPhoneThatWasOfflineForDaysBringsItsChangesAndOldOnesDoNotWin() {
        val (a, b, p) = twoPhones("s1", "s2")
        b.rename(p, "Old name")
        b.add(p, "s8")
        b.create("Made on a train", "s3")
        repeat(5) { day ->
            later(86_400_000)
            a.rename(p, "Day $day")
            a.add(p, "d$day")
            assertTrue(a.sync())
        }
        syncAll()
        assertSame()
        assertEquals(listOf("Day 4", "Made on a train"), a.names())
        assertEquals(setOf("s1", "s2", "s8", "d0", "d1", "d2", "d3", "d4"), a.songs(p).toSet())
    }

    @Test
    fun aClockThatIsWrongDoesNotUndoWhatTheUserSaw() {
        val (a, b, p) = twoPhones("s1")
        a.library.now = time + 10L * 365 * 86_400_000 // ten years ahead
        a.rename(p, "From the future")
        a.sync()
        b.library.now = time - 365L * 86_400_000 // a year behind
        b.sync()
        b.rename(p, "Now")
        assertTrue(b.sync())
        a.sync()
        assertEquals(listOf("Now"), a.names())
        assertEquals(listOf("Now"), b.names())
    }

    // Faults

    @Test
    fun anUploadCutOffAnywhereIsFinishedLaterWithoutDoubles() {
        val a = phone(user = null)
        val p = a.create("Long", *Array(30) { "s$it" })
        val before = a.everything()
        a.signIn("sam")
        listOf(Fault.BEFORE, Fault.AFTER, Fault.DENIED, Fault.AFTER, Fault.LATE).forEach { fault ->
            a.line.next = { if (a.line.pushing) fault else Fault.NONE }
            assertFalse("cut off: $fault", a.sync())
            assertTrue("what isn't confirmed still waits", a.waiting() > 0)
        }
        a.line.next = { Fault.NONE }
        assertTrue(a.sync())
        val b = phone()
        b.sync()
        assertEquals(before, a.everything())
        assertEquals(before, b.everything())
        assertEquals(30, b.songs(p).size)
    }

    @Test
    fun aDownloadCutOffBetweenPagesShowsNothingHalfAndGoesOn() {
        val a = phone()
        a.create("Long", *Array(1_300) { "s$it" })
        a.star("s1")
        assertTrue(a.sync())
        val b = phone()
        var asked = 0
        b.line.next = { if (asked++ == 1) Fault.AFTER else Fault.NONE }
        assertFalse(b.syncReached())
        assertEquals("nothing half", emptyList<String>(), b.names())
        val pulled = cloud.pulled
        b.line.next = { Fault.NONE }
        assertTrue(b.sync())
        assertEquals(a.everything(), b.everything())
        assertTrue("the first page wasn't fetched again", cloud.pulled - pulled < 1_000)
    }

    @Test
    fun oneChangeTheServerWillNotTakeDoesNotHoldUpTheOthers() = runBlocking {
        val a = phone(user = null)
        repeat(20) { a.star("s$it") }
        a.database.openHelper.writableDatabase.execSQL("UPDATE song SET title = 'refuse me' WHERE title = 'Song s7'")
        a.signIn("sam")
        a.sync()
        assertEquals("only that one waits", 1, a.waiting())
        val status = withTimeout(10_000) { a.syncer.status.first { it.state == SyncState.PROBLEM } }
        assertEquals(1 to 1, status.waiting to status.refused)
        val pushes = cloud.pushes
        a.sync()
        assertEquals("and isn't sent over and over", pushes, cloud.pushes)
        val b = phone()
        b.sync()
        assertEquals(19, b.stars().size)
        assertTrue("it is still on the phone", "s7" in a.stars())
        a.database.openHelper.writableDatabase.execSQL("UPDATE song SET title = 'Song s7' WHERE title = 'refuse me'")
        a.syncer.tryAgain()
        assertTrue("until the user asks again", a.sync())
    }

    @Test
    fun aChangeMadeWhileOneIsOnItsWayIsNotForgotten() {
        val (a, b, p) = twoPhones("s1")
        a.rename(p, "First")
        var asked = 0
        a.line.next = {
            if (asked++ == 0) a.rename(p, "Second") // as the request leaves
            Fault.NONE
        }
        a.sync()
        a.line.next = { Fault.NONE }
        syncAll()
        assertEquals(listOf("Second"), a.names())
        assertSame()
        assertEquals(listOf("Second"), b.names())
    }

    @Test
    fun aPhoneClosedWithChangesWaitingSendsThemAfterwards() {
        val name = "sync-restart-test.db"
        context.deleteDatabase(name)
        val first = SyncPhone(context, cloud, now = time, file = name)
        first.sync()
        first.create("Made offline", "s1", "s2")
        first.close()
        val again = SyncPhone(context, cloud, now = time, file = name).also { phones += it }
        assertTrue(again.waiting() > 0)
        assertTrue(again.sync())
        val b = phone()
        b.sync()
        assertSame()
        assertEquals(listOf("Made offline"), b.names())
        phones.remove(again)
        again.close()
        context.deleteDatabase(name)
    }

    /** The request that made the playlist hangs, the user deletes it, and only then does the first one arrive. */
    @Test
    fun aRequestThatArrivesLateDoesNotUndoWhatCameAfterIt() {
        val a = phone()
        a.sync()
        val p = a.create("Mistake", "s1")
        a.star("s1")
        a.line.next = { if (a.line.pushing) Fault.LATE else Fault.NONE }
        assertFalse(a.sync())
        later()
        a.delete(p)
        a.unstar("s1")
        a.line.next = { Fault.NONE }
        syncAll()
        val b = phone()
        b.sync()
        assertEquals("favourites []\n", b.everything())
        assertSame()
    }

    /** Five thousand songs, as on the user's phone after a big import. */
    @Test
    fun fiveThousandSongsGoUpAndDownInPiecesAndAChangeStaysSmall() {
        val count = 5_000
        val a = phone(user = null)
        val p = "11111111-2222-4333-8444-555555555555"
        a.database.openHelper.writableDatabase.apply {
            beginTransaction()
            execSQL("INSERT INTO playlist VALUES ('$p', 'All of it', $time, $time)")
            repeat(count) {
                execSQL("INSERT INTO song_identity (provider_id, external_id, song_id) VALUES ('test', 'big$it', 'id-$it')")
                execSQL("INSERT INTO song (song_id, title, updated_at) VALUES ('id-$it', 'Song $it', $time)")
                execSQL("INSERT INTO playlist_song (playlist_id, song_id, position, added_at) VALUES ('$p', 'id-$it', $it, $time)")
            }
            setTransactionSuccessful()
            endTransaction()
        }
        fun timed(what: String, block: () -> Unit) {
            val start = System.nanoTime()
            block()
            android.util.Log.i("SyncMeasure", "$what: ${(System.nanoTime() - start) / 1_000_000} ms")
        }
        a.signIn("sam")
        timed("first upload of $count") { assertTrue(a.sync()) }
        assertTrue("in pieces", cloud.pushes > 10)
        val b = phone()
        timed("first download of $count") { assertTrue(b.sync()) }
        assertEquals(a.songs(p), b.songs(p))
        later()
        val sent = cloud.sent
        a.library.now = time
        timed("move one of $count") { runBlocking { a.library.playlists.move(com.opentune.app.domain.model.PlaylistId(p), com.opentune.app.domain.model.SongId("id-4999"), null) } }
        timed("send it") { assertTrue(a.sync()) }
        assertEquals("one row", 1, cloud.sent - sent)
        timed("receive it") { assertTrue(b.sync()) }
        assertEquals("big4999", b.songs(p).first())
        assertEquals(a.songs(p), b.songs(p))
    }

    @Test
    fun aSmallChangeSendsOnlyItself() {
        val (a, b, p) = twoPhones(*Array(300) { "s$it" })
        b.sync()
        val sent = cloud.sent
        val pulled = cloud.pulled
        a.move(p, "s299", null)
        a.sync()
        assertEquals("one song moved, one row sent", 1, cloud.sent - sent)
        assertEquals("and nothing told back", 0, cloud.pulled - pulled)
        b.sync()
        assertEquals(1, cloud.pulled - pulled)
        assertSame()
        assertEquals("s299", b.songs(p).first())
    }

    /** With nobody asking: a change goes by itself, a lost connection is said, and its return is enough. */
    @Test
    fun itRunsByItselfAndGoesOnWhenTheConnectionReturns() = runBlocking {
        val a = phone()
        a.syncer.start()
        a.star("s1")
        withTimeout(10_000) { a.syncer.status.first { it.state == SyncState.SYNCED && it.waiting == 0 && it.lastSynced != null } }
        a.line.next = { Fault.BEFORE }
        a.star("s2")
        val offline = withTimeout(10_000) { a.syncer.status.first { it.state == SyncState.OFFLINE } }
        assertEquals(1, offline.waiting)
        withTimeout(10_000) { while (!a.syncer.status.first().let { it.state == SyncState.OFFLINE }) kotlinx.coroutines.delay(50) }
        a.line.next = { Fault.NONE }
        a.connected.emit(Unit)
        withTimeout(4_000) { a.syncer.status.first { it.state == SyncState.SYNCED && it.waiting == 0 } }
        a.line.next = { Fault.DENIED }
        a.star("s3")
        withTimeout(10_000) { a.syncer.status.first { it.state == SyncState.PROBLEM } }
        a.line.next = { Fault.NONE } // nobody asks: the next try is its own, about five seconds later
        withTimeout(12_000) { a.syncer.status.first { it.state == SyncState.SYNCED && it.waiting == 0 } }
        a.signOut()
        withTimeout(5_000) { a.syncer.status.first { it.state == SyncState.OFF } }
        assertEquals(listOf("s1", "s2", "s3"), a.stars())
    }

    // Accounts

    @Test
    fun signingOutKeepsTheLibraryAndLaterChangesGoToTheSameAccount() {
        val (a, b, p) = twoPhones("s1")
        val before = a.everything()
        a.signOut()
        assertTrue(a.sync())
        assertEquals(before, a.everything())
        a.add(p, "s2")
        a.star("s5")
        a.signIn("sam")
        syncAll()
        assertSame()
        assertEquals(listOf("s1", "s2"), b.songs(p))
    }

    @Test
    fun anotherAccountNeverMeetsTheFirstOnesLibrary() {
        val a = phone()
        a.star("s1")
        a.create("Sam's", "s1", "s2")
        a.sync()
        a.create("Sam's, not sent yet", "s3")
        val sams = a.everything()
        later()

        a.signIn("robin")
        assertTrue(a.sync())
        assertEquals("Robin starts with nothing", "favourites []\n", a.everything())
        a.create("Robin's", "s9")
        assertTrue(runBlocking { a.syncer.runOnce() })
        val robins = a.everything()
        val robinsOther = SyncPhone(context, cloud, "robin", time)
        robinsOther.sync()
        assertEquals("only Robin's went to Robin", listOf("Robin's"), robinsOther.names())
        robinsOther.close()

        later()
        a.signIn("sam")
        assertTrue(a.sync())
        assertEquals("all of Sam's is back", sams, a.everything())
        val samsOther = SyncPhone(context, cloud, "sam", time)
        samsOther.sync()
        assertEquals("and what was waiting was sent", sams, samsOther.everything())
        samsOther.close()

        a.signIn("robin")
        assertTrue(a.sync())
        assertEquals(robins, a.everything())
        a.checkSound()
    }

    @Test
    fun anAnswerThatComesAfterTheAccountChangedGoesNowhere() {
        val a = phone()
        a.create("Sam's", "s1")
        a.sync()
        val other = SyncPhone(context, cloud, "sam", time)
        other.sync()
        other.create("Sam's too", "s2")
        other.sync()
        other.close()
        runBlocking {
            val before = a.sync.account()!!
            val page = (cloud.pull("sam", a.database.syncDao().state()!!.phone, before.appliedRev, 100) as com.opentune.app.data.account.Reply.Given).value
            assertEquals(2, page.rows.size)
            a.sync.belongTo("robin", null)
            assertFalse(a.sync.take("sam", page))
        }
        assertEquals("favourites []\n", a.everything())
    }

    @Test
    fun aDeletedAccountLeavesTheMusicAndANewOneOfTheSamePersonGetsIt() {
        val a = phone()
        a.star("s1")
        a.create("Mine", "s1", "s2")
        a.sync()
        val before = a.everything()
        runBlocking { a.sync.forget("sam") }
        cloud.delete("sam")
        a.signOut()
        assertEquals(before, a.everything())
        assertEquals("nothing is kept of the account", 0, a.waiting())
        a.signIn("sam-2", "sam@melofy.test")
        assertTrue(a.sync())
        assertEquals(before, a.everything())
        val b = phone("sam-2")
        b.sync()
        assertEquals(before, b.everything())
    }

    /** It was deleted on another phone, so this one only learns that the person has a new id. */
    @Test
    fun theSamePersonWithANewIdKeepsTheirLibrary() {
        val a = phone()
        a.create("Mine", "s1")
        a.sync()
        val before = a.everything()
        cloud.delete("sam")
        a.signIn("sam-2", "SAM@melofy.test")
        assertTrue(a.sync())
        assertEquals(before, a.everything())
        val b = phone("sam-2")
        b.sync()
        assertEquals(before, b.everything())
    }

    /** Robin deletes their account on Sam's phone; Sam's library was set aside meanwhile. */
    @Test
    fun aLibrarySetAsideComesBackEvenWhenNobodyOwnsWhatIsShown() {
        val a = phone()
        a.create("Sam's", "s1")
        a.sync()
        a.signIn("robin")
        a.sync()
        runBlocking { a.sync.forget("robin") }
        a.signOut()
        a.signIn("sam")
        assertTrue(a.sync())
        assertEquals(listOf("Sam's"), a.names())
        a.checkSound()
    }

    @Test
    fun reinstallingAndSigningInBringsEverythingBack() {
        val a = phone()
        a.star("s1"); a.star("s4")
        val p = a.create("Mine", "s1", "s2", "s3")
        a.move(p, "s3", null)
        a.sync()
        val before = a.everything()
        val reinstalled = phone()
        assertTrue(reinstalled.sync())
        assertEquals(before, reinstalled.everything())
    }

    private fun SyncPhone.syncReached(): Boolean = runBlocking { syncer.runOnce() }
}
