package com.opentune.app.playback.state

import androidx.test.ext.junit.runners.AndroidJUnit4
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
import com.opentune.app.playback.testing.SavedQueues
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 3G round trips: a queue built through the controller is saved by the real service, the service
 * is stopped (as when the app goes), and a new service restores it.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class QueueRestartTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController

    @Inject lateinit var provider: ScriptedPlaybackProvider

    @Inject lateinit var upstream: FakeHttpUpstream

    @Inject lateinit var repository: PlaybackQueueRepository

    private lateinit var rig: QueueRig

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream)
    }

    @After
    fun tearDown() = rig.stop()

    @Test
    fun exactShuffleOrderSurvivesARestartAndLaterAddsFollowTheCurrentSong() {
        rig.start()
        val songs = rig.songs("a", "b", "c", "d", "e", "f", "g")
        rig.ok { play(songs.take(6), 2) }
        rig.awaitPlaying("c")
        rig.ok { setShuffle(true) }
        rig.await("shuffled") { it.shuffleEnabled }
        val order = shuffledIds()
        assertEquals("c", order.first())
        rig.ok { playPause() }
        awaitSaved("paused shuffle saved") { it.state.shuffleEnabled && !it.entries.any { e -> e.shufflePosition == null } }

        restart()

        rig.assertQueue("a", "b", "c", "d", "e", "f", current = "c")
        assertTrue(rig.state.shuffleEnabled)
        assertEquals("exact shuffle order restored", order, shuffledIds())
        assertEquals(PlayerStatus.IDLE, rig.state.status)

        rig.ok { addToQueue(listOf(songs[6])) }
        rig.await("g added") { it.queue.size == 7 }
        val after = shuffledIds()
        assertEquals("c", after.first())
        assertEquals("old order kept", order, after - "g")
    }

    @Test
    fun repeatAllAndRepeatOneSurviveARestart() {
        rig.start()
        rig.ok { play(rig.songs("a", "b"), 0) }
        rig.awaitPlaying("a")
        rig.ok { cycleRepeat() } // OFF → ALL
        rig.ok { playPause() }
        awaitSaved("repeat ALL saved") { it.state.repeatMode == SavedRepeatMode.ALL }

        restart()
        assertEquals(RepeatMode.ALL, rig.state.repeatMode)

        rig.ok { cycleRepeat() } // ALL → ONE
        awaitSaved("repeat ONE saved") { it.state.repeatMode == SavedRepeatMode.ONE }
        restart()
        assertEquals(RepeatMode.ONE, rig.state.repeatMode)
        rig.assertQueue("a", "b", current = "a")
    }

    @Test
    fun positionIsSavedOnPauseAndRestored() {
        rig.start()
        rig.ok { play(rig.songs("a", "b"), 1) }
        rig.await("b past 2 s") { it.isPlaying && it.position.inWholeMilliseconds > 2_000 }
        rig.ok { playPause() }
        val paused = rig.await("paused") { !it.isPlaying }.position.inWholeMilliseconds
        // The controller's position is Media3's estimate; the player's own (saved) one may differ slightly.
        awaitSaved("position saved") { it.state.currentSongId == "b" && kotlin.math.abs(it.state.positionMs - paused) < 1_000 }
        val savedPosition = (runBlocking { repository.load() } as AppResult.Success).value!!.state.positionMs
        assertTrue("saved $savedPosition", savedPosition > 1_000)

        restart()

        rig.assertQueue("a", "b", current = "b")
        assertEquals(savedPosition, rig.state.position.inWholeMilliseconds)
    }

    @Test
    fun clearedQueueIsSavedAndNotRestoredOrResumed() {
        rig.start()
        rig.ok { play(rig.songs("a", "b"), 0) }
        rig.awaitPlaying("a")
        rig.ok { clearQueue() }
        awaitSaved("empty queue saved") { it.entries.isEmpty() && it.state.queueLength == 0 }

        restart(expectSongs = false)
        assertTrue(rig.state.queue.isEmpty())

        val raw = rig.rawController()
        ServiceTestHarness.onMain { raw.play() } // Play on an empty player asks for resumption
        Thread.sleep(2_000)
        assertTrue("nothing resumed after a clear", rig.state.queue.isEmpty())
        assertFalse(rig.state.isPlaying)
    }

    @Test
    fun playOnAnEmptyPlayerResumesTheSavedQueue() {
        rig.start()
        rig.await("connected") { it.connection == ConnectionStatus.CONNECTED }
        rig.songs("a", "b", "c")
        // Saved after this service started empty (as by an earlier process), so only resumption can load it.
        seed(SavedQueues.queue("a", "b", "c", current = "b", positionMs = 4_000))

        val raw = rig.rawController()
        ServiceTestHarness.onMain { raw.play() }

        val playing = rig.awaitPlaying("b")
        rig.assertQueue("a", "b", "c", current = "b")
        assertTrue("position ${playing.position}", playing.position.inWholeMilliseconds >= 4_000)
    }

    @Test
    fun songsAddedWhileTheServiceStartsGoAfterTheRestoredQueue() {
        seed(SavedQueues.queue("a", "b"))
        val extra = rig.song("c")

        rig.start()
        rig.ok { addToQueue(listOf(extra)) } // sent at once, while the restore may still be loading

        rig.await("three songs") { it.queue.size == 3 }
        rig.assertQueue("a", "b", "c", current = "a")
        assertFalse(rig.state.isPlaying)
    }

    @Test
    fun playingANewListWhileTheServiceStartsReplacesTheRestoredQueue() {
        seed(SavedQueues.queue("a", "b"))
        val fresh = rig.songs("x", "y")

        rig.start()
        rig.ok { play(fresh, 0) }

        rig.awaitPlaying("x")
        rig.assertQueue("x", "y", current = "x")
    }

    /** Stops the service (its final save runs), starts a new one and waits for the restored queue. */
    private fun restart(expectSongs: Boolean = true) {
        rig.stopServiceKeepingQueue()
        rig.startCollecting()
        rig.await("restarted") { it.connection == ConnectionStatus.CONNECTED && (!expectSongs || it.queue.isNotEmpty()) }
        if (!expectSongs) Thread.sleep(1_500)
    }

    private fun shuffledIds(): List<String> {
        val ids = rig.ids()
        return rig.shuffledOrder().map { ids[it] }
    }

    private fun seed(queue: SavedQueue) {
        val result = runBlocking { repository.saveQueue(queue) }
        assertTrue("seeding failed: $result", result is AppResult.Success)
    }

    private fun awaitSaved(what: String, condition: (SavedQueue) -> Boolean) {
        val met = ServiceTestHarness.waitUntil(5_000) {
            (runBlocking { repository.load() } as? AppResult.Success)?.value?.let(condition) == true
        }
        assertTrue("$what; saved: ${runBlocking { repository.load() }}", met)
    }
}
