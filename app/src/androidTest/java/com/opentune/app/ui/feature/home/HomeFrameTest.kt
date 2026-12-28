package com.opentune.app.ui.feature.home

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.BuildConfig
import com.opentune.app.MainActivity
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.glass.SpecimenCovers
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * How smoothly Home draws: the carousel swiped and the tabs switched, each with glass and with solid panels. Real touches (`input swipe`), counted by
 * Android's own frame statistics (`dumpsys gfxinfo`); the numbers go to the log, tag
 * `MelofyMeasure`. Skipped unless run by hand with `-e melofyMeasure true`: an emulator's speed is
 * no test, and a debug build is slower than the release.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HomeFrameTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository
    @Inject lateinit var history: PlayHistoryRepository
    @Inject lateinit var database: OpenTuneDatabase

    private val device = InstrumentationRegistry.getInstrumentation()

    @Test
    fun homeDrawsInTime() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyMeasure") == "true")
        hilt.inject()
        val covers = SpecimenCovers(device.targetContext).songs
        runBlocking {
            appearance.update { it.copy(theme = ThemeChoice.DARK) }
            covers.forEachIndexed { index, song ->
                val id = "s$index"
                database.songIdentityDao().insert(SongIdentityEntity(id, "test", "ref-$id"))
                repeat(if (index < 6) 8 - index else 1) { history.record(SongDetails(SongId(id), song.title, song.artist, artworkUrl = song.cover)) }
            }
        }
        val songs = covers.mapIndexed { index, song -> UiFixtures.entry("s$index", song.title, song.artist, song.cover) }
        player.state.value = UiFixtures.playing(*songs.toTypedArray(), index = 1)
        // No Compose test rule: under one, Compose runs on the test's own clock and the window
        // draws only when the test waits, so Android would count no frames.
        val activity = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(4_000)
        val rounds = InstrumentationRegistry.getArguments().getString("melofyRounds")?.toIntOrNull() ?: 3
        for (solid in listOf(false, true)) {
            runBlocking { appearance.update { it.copy(solidPanels = solid) } }
            pause()
            val panels = if (solid) "solid" else "glass"
            repeat(rounds) { round ->
                measure("carousel, $panels, run ${round + 1}") { carousel() }
                measure("tabs, $panels, run ${round + 1}") { tabs() }
            }
        }
        runBlocking { appearance.update { it.copy(solidPanels = false, theme = ThemeChoice.SYSTEM) } }
        activity.close()
    }

    private fun carousel() {
        val (w, h) = screen()
        repeat(SWIPES) { i ->
            val (from, to) = if (i % 4 < 2) 0.85 to 0.15 else 0.15 to 0.85
            shell("input swipe ${(w * from).toInt()} ${(h * 0.42).toInt()} ${(w * to).toInt()} ${(h * 0.42).toInt()} 250")
        }
    }

    private fun tabs() {
        val (w, h) = screen()
        // The tab bar's three tabs, at the foot of an upright phone: Library, then Home, in turn.
        repeat(SWIPES) { i ->
            val x = if (i % 2 == 0) w * 0.40 else w * 0.16
            shell("input tap ${x.toInt()} ${(h * 0.925).toInt()}")
            Thread.sleep(400)
        }
    }

    private fun measure(name: String, run: () -> Unit) {
        shell("dumpsys gfxinfo ${PACKAGE} reset")
        run()
        pause()
        val stats = shell("dumpsys gfxinfo $PACKAGE").lines()
        fun line(label: String) = stats.firstOrNull { it.trim().startsWith(label) }?.substringAfter(":")?.trim() ?: "?"
        Log.i(
            TAG,
            "$name: frames ${line("Total frames rendered")}, janky ${line("Janky frames:")}, " +
                "50th ${line("50th percentile")}, 90th ${line("90th percentile")}, 99th ${line("99th percentile")}, " +
                "slow UI thread ${line("Number Slow UI thread")}, slow draw ${line("Number Slow issue draw commands")}",
        )
    }

    private fun screen(): Pair<Int, Int> = device.targetContext.resources.displayMetrics.let { it.widthPixels to it.heightPixels }

    private fun pause() = Thread.sleep(1_200)

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(device.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private companion object {
        const val TAG = "MelofyMeasure"
        const val PACKAGE = BuildConfig.APPLICATION_ID
        const val SWIPES = 12
    }
}
