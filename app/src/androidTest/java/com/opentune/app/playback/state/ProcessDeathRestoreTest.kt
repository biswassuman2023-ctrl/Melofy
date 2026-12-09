package com.opentune.app.playback.state

import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.domain.repository.PlaybackQueueRepository
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import com.opentune.app.testing.TestDatabaseModule
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.File
import java.util.Properties
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 3H, run by hand only: queue restore after a **real process death**, in two instrumentation runs
 * with a real Room file ([FILE]): given this argument, [TestDatabaseModule] opens that file instead
 * of its in-memory database (Hilt can't uninstall a `@TestInstallIn` module for one test).
 *
 * - `-e melofyProcessDeath step1`: builds and pauses a shuffled, repeat-ALL queue, waits until
 *   the debounced save is in the file, writes what to expect (and this process id) to [EXPECTED],
 *   then ends **without** stopping the service: when the instrumentation ends, Android kills the
 *   process, so `onDestroy` and the final save never run (the save must already be on disk).
 * - On the host, between the steps: `adb shell pidof com.opentune.app` must print nothing.
 * - `-e melofyProcessDeath step2`: checks it runs in a new process, then that the service
 *   restores the queue paused, with no provider call or stream opened, and that Play resumes it.
 *
 * Step 2 still runs under instrumentation (the app has no UI that starts playback before Phase 4).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ProcessDeathRestoreTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController

    @Inject lateinit var provider: ScriptedPlaybackProvider

    @Inject lateinit var upstream: FakeHttpUpstream

    @Inject lateinit var repository: PlaybackQueueRepository

    private val step = InstrumentationRegistry.getArguments().getString(TestDatabaseModule.PROCESS_DEATH_ARGUMENT)
    private val context get() = ServiceTestHarness.context
    private val expectedFile get() = File(context.filesDir, EXPECTED)
    private var rig: QueueRig? = null

    @Before
    fun setUp() {
        assumeTrue("run by hand with -e melofyProcessDeath step1|step2", step == "step1" || step == "step2")
        if (step == "step1") {
            context.deleteDatabase(FILE)
            expectedFile.delete()
        }
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        // Step 1 must leave the service alone (no clear, no stop): the process death ends it.
        if (step == "step2") {
            rig?.stop()
            context.deleteDatabase(FILE)
            expectedFile.delete()
        }
    }

    @Test
    fun queueSurvivesARealProcessDeath() {
        when (step) {
            "step1" -> buildAndPause()
            "step2" -> restoreInNewProcess()
        }
    }

    private fun buildAndPause() {
        val rig = QueueRig(controller, provider, upstream).also { this.rig = it; it.start(); it.watchService() }
        rig.ok { play(rig.songs(*IDS, toneMs = 60_000), 3) }
        rig.awaitPlaying("d")
        rig.ok { setShuffle(true) }
        rig.awaitTrue("d first in the shuffled order") { rig.shuffledOrder().firstOrNull() == 3 }
        rig.ok { cycleRepeat() } // OFF → ALL
        rig.ok { seekTo(12.seconds) }
        rig.await("d past 12 s") { it.isPlaying && it.position.inWholeMilliseconds >= 12_000 }
        rig.ok { playPause() }
        rig.await("paused") { !it.isPlaying }
        val pausedAt = ServiceTestHarness.onMain { rig.rawController().currentPosition } // the service's own, not an estimate
        val shuffled = rig.shuffledOrder().map { IDS[it] }

        val saved = awaitSaved { it.state.currentSongId == "d" && it.state.repeatMode == SavedRepeatMode.ALL && it.state.shuffleEnabled && it.entries.size == 6 && kotlin.math.abs(it.state.positionMs - pausedAt) <= 500 }
        val ranked = saved.entries.sortedBy { it.shufflePosition }.map { it.songId }
        assertEquals("saved shuffle order", shuffled, ranked)
        Properties().apply {
            setProperty("pid", Process.myPid().toString())
            setProperty("position", saved.state.positionMs.toString())
            setProperty("shuffled", shuffled.joinToString(","))
        }.let { properties -> expectedFile.outputStream().use { properties.store(it, null) } }
        rig.events.add("test", "step 1 done: pid ${Process.myPid()}, saved at ${saved.state.positionMs} ms")
    }

    private fun restoreInNewProcess() {
        assertTrue("run step1 first", expectedFile.exists())
        val expected = Properties().apply { expectedFile.inputStream().use { load(it) } }
        assertNotEquals("step 2 must run in a new process", expected.getProperty("pid"), Process.myPid().toString())
        val position = expected.getProperty("position").toLong()
        assertEquals("the save in the file before the service starts", position, (load() ?: error("nothing saved")).state.positionMs)

        val rig = QueueRig(controller, provider, upstream).also { this.rig = it }
        rig.songs(*IDS, toneMs = 60_000) // stream content lives in memory, so it went with the old process
        rig.start()
        val restored = rig.await("restored") { it.connection == ConnectionStatus.CONNECTED && it.queue.size == 6 }

        rig.assertQueue(*IDS, current = "d")
        assertEquals(position, restored.position.inWholeMilliseconds)
        assertTrue(restored.shuffleEnabled)
        assertEquals(RepeatMode.ALL, restored.repeatMode)
        assertEquals(expected.getProperty("shuffled").split(","), rig.shuffledOrder().map { IDS[it] })
        Thread.sleep(2_000) // give a wrongly started load time to show up
        assertEquals(PlayerStatus.IDLE, rig.state.status)
        assertFalse(rig.state.playWhenReady)
        assertEquals("no provider call before Play", 0, provider.resolveCount)
        assertTrue("no stream opened before Play", upstream.openedSpecs.isEmpty())
        assertFalse("not in the foreground before Play", ServiceTestHarness.isServiceInForeground())

        rig.ok { playPause() }
        val playing = rig.awaitPlaying("d")
        assertTrue("resumed at ${playing.position}", playing.position.inWholeMilliseconds >= position)
        assertTrue(provider.resolveCount > 0)
    }

    private fun load(): SavedQueue? = (runBlocking { repository.load() } as AppResult.Success).value

    private fun awaitSaved(condition: (SavedQueue) -> Boolean): SavedQueue {
        var last: SavedQueue? = null
        val met = ServiceTestHarness.waitUntil(5_000) { load()?.also { last = it }?.let(condition) == true }
        assertTrue("save did not reach the file; last: $last", met)
        return checkNotNull(last)
    }

    private companion object {
        const val FILE = TestDatabaseModule.PROCESS_DEATH_FILE
        const val EXPECTED = "process-death-expected.properties"
        val IDS = arrayOf("a", "b", "c", "d", "e", "f")
    }
}
