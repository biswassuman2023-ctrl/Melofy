package com.opentune.app.data.sync

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.model.ThemeChoice
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/** Settings and the play history between two phones (the rules of CLAUDE.md §7.26). */
@RunWith(AndroidJUnit4::class)
class ExtrasSyncTest {

    private val arguments = InstrumentationRegistry.getArguments()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var time = 1_700_000_000_000L
    private val cloud = FakeCloud { time }
    private val phones = ArrayList<SyncPhone>()

    /** A phone whose first run is done, so that it can be told what else to keep. */
    private fun phone(settings: Boolean = false, history: Boolean = false, user: String = "sam", before: SyncPhone.() -> Unit = {}) =
        SyncPhone(context, cloud, user, time).also {
            phones += it
            it.before()
            assertTrue(it.sync())
            it.keep(settings, history)
        }

    private fun later(millis: Long = 60_000) {
        time = maxOf(time, phones.maxOfOrNull { it.library.now } ?: 0) + millis
        phones.forEach { it.library.now = time }
    }

    private fun syncAll(rounds: Int = 2) = repeat(rounds) { phones.forEach { later(20_000); assertTrue(it.sync()); it.checkSound() } }

    private fun SyncPhone.look() = runBlocking { appearance.appearance.first() }
    private fun SyncPhone.sound() = runBlocking { playback.settings.first() }
    private fun SyncPhone.theme(theme: ThemeChoice) = runBlocking { appearance.update { it.copy(theme = theme) } }

    @After
    fun tearDown() = phones.forEach { it.close() }

    // Settings

    @Test
    fun nothingButTheLibraryIsKeptUntilTheUserSaysSo() {
        val a = phone { theme(ThemeChoice.LIGHT); play("s1") }
        syncAll()
        assertEquals(null, cloud.setting("sam", "theme"))
        assertTrue(cloud.historyOf("sam").isEmpty())
        a.keep(settings = true, history = false)
        syncAll()
        assertEquals("LIGHT", cloud.setting("sam", "theme"))
        assertTrue("one is not the other", cloud.historyOf("sam").isEmpty())
    }

    @Test
    fun aPhoneThatJoinsTakesTheAccountsSettingsButKeepsWhatIsAboutThePhone() {
        val a = phone(settings = true) {
            runBlocking {
                appearance.update { it.copy(theme = ThemeChoice.LIGHT, lessMotion = true, solidPanels = true) }
                playback.update { it.copy(wifiQuality = QualityChoice.LOSSLESS, mobileQuality = QualityChoice.LOW, preferOwnServer = true, downloadOnMobile = true) }
                lyrics.setShowLyrics(false)
                lyricsSources.setEnabled(lyricsSources.sources.first().first().id, false)
                view.setFavouritesSort(FavouritesSort.TITLE)
            }
        }
        a.sync()
        val b = phone(settings = true) { runBlocking { theme(ThemeChoice.SYSTEM); playback.update { it.withOutput(OutputFormat.FLOAT_32) } } }
        syncAll()
        assertEquals(ThemeChoice.LIGHT, b.look().theme)
        assertTrue(b.look().lessMotion)
        assertEquals(QualityChoice.LOSSLESS to QualityChoice.LOW, b.sound().wifiQuality to b.sound().mobileQuality)
        runBlocking {
            assertFalse(b.lyrics.showLyrics.first())
            assertEquals(listOf(false, true), b.lyricsSources.sources.first().map { it.use.enabled })
            assertEquals(FavouritesSort.TITLE, b.view.favouritesSort.first())
        }
        assertFalse("glass is about the phone", b.look().solidPanels)
        assertEquals("and so is the output", OutputFormat.FLOAT_32, b.sound().output)
        assertFalse("and the music server", b.sound().preferOwnServer || b.sound().downloadOnMobile)
        assertEquals(ThemeChoice.LIGHT, a.look().theme)
        // What leaves the phone, by name. A new setting has to be added here on purpose.
        val names = listOf("theme", "less_motion", "wifi_quality", "mobile_quality", "skip_silence", "show_lyrics", "favourites_sort", "lyrics_source_unison", "lyrics_source_lrclib")
        assertEquals(names.toSet(), cloud.settingNames("sam"))
    }

    @Test
    fun ofTwoChoicesMadeApartTheLaterHoldsAndOthersAreLeftAlone() {
        val a = phone(settings = true)
        val b = phone(settings = true)
        syncAll()
        a.theme(ThemeChoice.SYSTEM)
        assertTrue(runBlocking { a.settings.watch().first() }) // noticed at once, sent much later
        later()
        b.theme(ThemeChoice.LIGHT)
        runBlocking { b.settings.watch().first(); a.playback.update { it.copy(mobileQuality = QualityChoice.MEDIUM) } }
        syncAll()
        assertEquals(listOf(ThemeChoice.LIGHT, ThemeChoice.LIGHT), phones.map { it.look().theme })
        assertEquals("another setting isn't touched by it", listOf(QualityChoice.MEDIUM, QualityChoice.MEDIUM), phones.map { it.sound().mobileQuality })
    }

    @Test
    fun aChoiceMadeOfflineWaitsAndALostAnswerChangesNothing() {
        val a = phone(settings = true)
        val b = phone(settings = true)
        syncAll()
        a.line.next = { Fault.BEFORE }
        a.theme(ThemeChoice.SYSTEM)
        assertFalse(a.sync())
        assertEquals("it holds here meanwhile", ThemeChoice.SYSTEM, a.look().theme)
        a.line.next = { Fault.AFTER }
        later()
        a.sync()
        a.line.next = { Fault.NONE }
        syncAll()
        assertEquals(ThemeChoice.SYSTEM, b.look().theme)
        a.keep(settings = false)
        b.theme(ThemeChoice.LIGHT)
        syncAll()
        assertEquals("turned off, the phone goes its own way", ThemeChoice.SYSTEM, a.look().theme)
    }

    @Test
    fun aValueFromANewerVersionIsNeitherTakenNorOverwritten() {
        val a = phone(settings = true)
        a.sync()
        runBlocking { cloud.settings("sam", "newer", listOf(CloudChoice("theme", "SEPIA", time + 1, Long.MAX_VALUE), CloudChoice("future", "x", 1, 0))) }
        time += 10
        runBlocking { cloud.settings("sam", "newer", listOf(CloudChoice("theme", "SEPIA", time, 0))) }
        syncAll(3)
        assertEquals(ThemeChoice.DARK, a.look().theme)
        assertEquals("SEPIA", cloud.setting("sam", "theme"))
        a.theme(ThemeChoice.SYSTEM)
        syncAll()
        assertEquals("the user's own choice is another matter", "SYSTEM", cloud.setting("sam", "theme"))
    }

    // What was played

    @Test
    fun playsOfAllPhonesAddUpAndSendingAgainCountsNothingTwice() {
        val a = phone(history = true) { play("s1", 3); play("s2") }
        syncAll()
        val b = phone(history = true) { play("s1", 2); play("s3") }
        syncAll(3)
        val all = listOf("s1|5", "s2|1", "s3|1")
        assertEquals(all, a.plays())
        assertEquals(all, b.plays())
        assertEquals("and the last time is the later one", a.lastPlays(), b.lastPlays())
        a.line.next = { if (a.line.pushing) Fault.AFTER else Fault.NONE } // it arrives, but the phone never hears
        a.play("s1")
        repeat(3) { a.sync() }
        a.line.next = { Fault.NONE }
        syncAll()
        assertEquals("s1|6", b.plays().first())
        assertEquals(a.plays(), b.plays())
        a.keep(history = false)
        a.play("s1")
        syncAll()
        assertEquals("nothing is sent while it is off", "s1|6", b.plays().first())
        a.keep(history = true)
        syncAll()
        assertEquals("turned on again, nothing is counted twice", listOf("s1|7", "s1|7"), phones.map { it.plays().first() })
    }

    @Test
    fun clearingReachesTheOtherPhonesAndWhatWasPlayedSinceStays() {
        val a = phone(history = true) { play("s1", 3) }
        val b = phone(history = true) { play("s2") }
        syncAll(3)
        b.line.next = { Fault.BEFORE }
        b.play("s1")
        b.play("old")
        later()
        a.clearPlays()
        later()
        b.play("s2")
        b.play("new")
        a.sync()
        b.line.next = { Fault.NONE }
        syncAll(3)
        assertEquals("only what was played after it", listOf("new|1", "s2|1"), a.plays())
        assertEquals(a.plays(), b.plays())
        assertEquals("nothing of the rest is left in the cloud", setOf("test/new", "test/s2"), cloud.historyOf("sam").keys)
    }

    @Test
    fun aSongTakenOutIsGoneEverywhereUnlessItIsPutBackInTime() {
        val a = phone(history = true) { play("s1", 3); play("s2") }
        val b = phone(history = true) { play("s1") }
        syncAll(3)
        later()
        val removed = a.forget("s1")!!
        a.sync()
        assertEquals("for as long as it can be put back only this phone knows", listOf("s1|4", "s2|1"), b.also { it.sync() }.plays())
        runBlocking { a.library.history.restore(removed) }
        syncAll(3)
        assertEquals(listOf("s1|4", "s2|1"), a.plays())
        assertEquals(a.plays(), b.plays())
        a.forget("s1")
        syncAll(3)
        assertEquals(listOf("s2|1"), a.plays())
        assertEquals(a.plays(), b.plays())
        b.play("s1")
        syncAll(3)
        assertEquals("played again, it counts anew", listOf("s1|1", "s2|1"), a.plays())
        assertEquals(a.plays(), b.plays())
    }

    @Test
    fun whileNothingIsRememberedNothingPlayedIsSentOrFetchedButClearingStillIs() {
        val a = phone(history = true) { play("s1") }
        val b = phone(history = true)
        syncAll()
        runBlocking { a.remember.setRememberPlays(false) }
        a.play("s2") // the service wouldn't record it; even if something did, it stays here
        b.play("s3")
        syncAll()
        assertEquals(listOf("s1|1", "s2|1"), a.plays())
        assertEquals(setOf("test/s1", "test/s3"), cloud.historyOf("sam").keys)
        a.clearPlays()
        syncAll()
        assertTrue(cloud.historyOf("sam").isEmpty())
        assertTrue(b.plays().isEmpty())
    }

    @Test
    fun theNewest500AreKeptAndAPhoneThatJoinsLosesNothingOfItsOwn() {
        val a = phone(history = true)
        repeat(480) { a.play("a$it") }
        syncAll()
        val b = phone(history = true)
        repeat(40) { b.play("b$it") }
        syncAll(3)
        assertEquals(500, a.plays().size)
        assertEquals(a.plays(), b.plays())
        assertEquals(500, cloud.historyOf("sam").size)
        a.clearPlays()
        syncAll()
        val c = phone(history = true) { library.now -= 3_600_000; play("mine") }
        syncAll(3)
        assertEquals("cleared before this phone joined: it isn't sent, but it isn't taken from it either", listOf("mine|1"), c.plays())
        assertTrue(a.plays().isEmpty())
    }

    @Test
    fun anotherAccountNeverSeesWhatWasPlayed() {
        val a = phone(settings = true, history = true) { play("s1", 2) }
        a.theme(ThemeChoice.LIGHT)
        syncAll()
        a.signIn("robin")
        assertTrue(a.sync())
        assertTrue("put aside with the library", a.plays().isEmpty())
        assertEquals("both are off for somebody new", listOf("0|0"), a.switches())
        a.keep(settings = true, history = true)
        a.play("r1")
        syncAll()
        assertEquals(setOf("test/r1"), cloud.historyOf("robin").keys)
        a.signIn("sam")
        syncAll()
        assertEquals(listOf("s1|2"), a.plays())
        assertEquals("and still on for the first", listOf("1|1"), a.switches())
        assertEquals(setOf("test/s1"), cloud.historyOf("sam").keys)
        a.signOut()
        a.play("s1")
        later()
        a.sync()
        assertEquals("signed out, nothing is sent", 2, cloud.historyOf("sam")["test/s1"])
        assertEquals(listOf("s1|3"), a.plays())
    }

    @Test
    fun aCloudThatWasSetBackIsGivenTheHistoryAgain() {
        val a = phone(settings = true, history = true) { play("s1", 2) }
        syncAll()
        cloud.delete("sam")
        syncAll(3)
        assertEquals(listOf("s1|2"), a.plays())
        assertEquals(2, cloud.historyOf("sam")["test/s1"])
        assertEquals(Appearance().theme.name, cloud.setting("sam", "theme"))
    }

    /** `-e melofySeed 17` repeats one; `-e melofyPostgres 5599` runs against the real rules. */
    @Test
    fun historiesThatChangeAtRandomEndUpTheSame() {
        val one = arguments.getString("melofySeed")?.toInt()
        val postgres = arguments.getString("melofyPostgres")?.toInt()
        val from = arguments.getString("melofyFrom")?.toInt() ?: 0
        for (seed in one?.let { it..it } ?: (from until from + (arguments.getString("melofySeeds")?.toInt() ?: 20))) {
            val random = Random(seed)
            var now = 1_700_000_000_000L
            val cloud: CloudLibrary = postgres?.let(::PostgresCloud) ?: FakeCloud { now }
            val user = if (postgres == null) "sam" else "00000000-0000-4000-b000-%04x%08x".format(seed, System.nanoTime().toInt())
            val phones = List(2 + seed % 2) { SyncPhone(context, cloud, user, now) }
            val log = ArrayList<String>()
            try {
                phones.forEach { it.sync(); it.keep(history = true) }
                repeat(200) {
                    now += random.nextLong(1_001, if (random.nextInt(15) == 0) 86_400_000 else 15_000)
                    val phone = phones.random(random)
                    phone.library.now = now
                    val key = "r${random.nextInt(8)}"
                    val what = random.nextInt(100)
                    log += "${phones.indexOf(phone)} " + when {
                        what < 40 -> {
                            phone.line.next = { if (random.nextInt(4) == 0) Fault.entries[random.nextInt(1, 5)] else Fault.NONE }
                            "sync ${phone.sync()}"
                        }
                        what < 85 -> "play $key".also { phone.play(key) }
                        what < 93 -> "forget $key".also { phone.forget(key)?.takeIf { random.nextBoolean() }?.let { runBlocking { phone.library.history.restore(it) } } }
                        else -> "clear".also { phone.clearPlays() }
                    } + " -> ${phone.plays()}"
                    now = maxOf(now, phone.library.now)
                    phone.checkSound()
                }
                repeat(4) { phones.forEach { now += 20_000; it.library.now = now; it.line.next = { Fault.NONE }; it.sync(); log += "end ${phones.indexOf(it)} -> ${it.plays()}" } }
                val fresh = SyncPhone(context, cloud, user, now)
                fresh.sync()
                fresh.keep(history = true)
                fresh.sync()
                phones.forEachIndexed { i, phone -> assertEquals("phone $i, seed $seed", fresh.plays(), phone.plays()) }
                fresh.close()
            } catch (e: AssertionError) {
                log.forEach { Log.i("ExtrasSyncTest", "seed $seed: $it") }
                throw e
            } finally {
                phones.forEach { it.close() }
            }
        }
    }
}
