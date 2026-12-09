package com.opentune.app.playback.service

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.repository.PlaybackQueueRepository
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.SavedQueues
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.delay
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
 * The real service warms providers up on the user's first Play only (CLAUDE.md §3.2): never when
 * it starts, restores the queue or a controller connects; once per lifetime; without delaying
 * playback; and a failed warm-up neither breaks playback nor stops a later retry.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class FirstPlayWarmUpServiceTest {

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
        rig.songs("a", "b", "c", "d") // stream content only
    }

    @After
    fun tearDown() = rig.stop()

    @Test
    fun serviceStartAndControllerConnectionDoNotWarmUp() {
        rig.start()
        awaitConnectedAndSettled()
        assertTrue("service running", ServiceTestHarness.isServiceRunning())
        assertEquals("warm-ups after start and connection", 0, provider.warmUpCount)

        rig.stopCollecting()
        rig.disconnect()
        rig.startCollecting()
        awaitConnectedAndSettled()

        assertEquals("warm-ups after reconnecting", 0, provider.warmUpCount)
        assertEquals(0, provider.resolveCount)
    }

    @Test
    fun queueRestorationDoesNotWarmUpButTheFirstPlayDoes() {
        seed(SavedQueues.queue("a", "b", "c", current = "b", positionMs = 5_000))

        rig.start()
        rig.await("queue restored") { it.connection == ConnectionStatus.CONNECTED && it.queue.isNotEmpty() }
        Thread.sleep(1_500) // give a wrong warm-up time to show up
        assertEquals("warm-ups during restore", 0, provider.warmUpCount)
        assertEquals("resolves during restore", 0, provider.resolveCount)

        rig.ok { playPause() }
        rig.awaitPlaying("b")
        awaitWarmUps(1)
    }

    @Test
    fun firstPlayWarmsUpOnceAndRepeatedPlaysDoNotWarmUpAgain() {
        rig.start()
        rig.ok { play(rig.songs("a", "b", "c"), 0) }
        rig.awaitPlaying("a")
        awaitWarmUps(1)

        repeat(2) {
            rig.ok { playPause() } // pause
            rig.awaitTrue("paused") { !rig.state.playWhenReady }
            rig.ok { playPause() } // play
            rig.awaitPlaying("a")
        }
        rig.ok { skipToNext() }
        rig.awaitPlaying("b")
        rig.ok { playNow(rig.song("d")) }
        rig.awaitPlaying("d")
        Thread.sleep(1_000)

        assertEquals("warm-ups after several plays", 1, provider.warmUpCount)
    }

    @Test
    fun playsArrivingDuringASlowWarmUpStartNoSecondOneAndPlaybackIsNotDelayed() {
        val finished = AtomicBoolean(false)
        provider.onWarmUp = {
            delay(WARM_UP_MS)
            finished.set(true)
            AppResult.Success(Unit)
        }
        rig.start()

        rig.ok { play(rig.songs("a", "b"), 0) }
        rig.ok { playPause() } // pause
        rig.ok { playPause() } // play
        rig.ok { playPause() } // pause
        rig.ok { playPause() } // play
        rig.awaitPlaying("a")

        assertFalse("the song played before the warm-up finished", finished.get())
        assertEquals("warm-ups while the first is running", 1, provider.warmUpCount)

        ServiceTestHarness.waitUntil(WARM_UP_MS + 5_000) { finished.get() }
        assertTrue("warm-up finished", finished.get())
        rig.ok { playPause() } // pause
        rig.awaitTrue("paused") { !rig.state.playWhenReady }
        rig.ok { playPause() } // play
        rig.awaitPlaying("a")
        Thread.sleep(1_000)
        assertEquals("warm-ups after it succeeded", 1, provider.warmUpCount)
    }

    @Test
    fun failedWarmUpDoesNotBreakPlaybackAndALaterPlayRetries() {
        provider.onWarmUp = { AppResult.Failure(AppError.Network) }
        rig.start()

        rig.ok { play(rig.songs("a", "b"), 0) }
        val playing = rig.awaitPlaying("a")
        assertTrue(playing.isPlaying)
        awaitWarmUps(1)
        assertEquals(null, rig.state.problem)

        provider.onWarmUp = { AppResult.Success(Unit) }
        rig.ok { playPause() } // pause
        rig.awaitTrue("paused") { !rig.state.playWhenReady }
        rig.ok { playPause() } // play: the failed warm-up is tried again
        rig.awaitPlaying("a")
        awaitWarmUps(2)

        rig.ok { skipToNext() }
        rig.awaitPlaying("b")
        Thread.sleep(1_000)
        assertEquals("no warm-up after a successful one", 2, provider.warmUpCount)
    }

    private fun awaitWarmUps(expected: Int) {
        ServiceTestHarness.waitUntil(5_000) { provider.warmUpCount >= expected }
        Thread.sleep(500) // a duplicate would show up here
        assertEquals("warm-ups", expected, provider.warmUpCount)
    }

    private fun awaitConnectedAndSettled() {
        rig.await("connected") { it.connection == ConnectionStatus.CONNECTED }
        Thread.sleep(1_500)
    }

    private fun seed(queue: SavedQueue) {
        val result = runBlocking { repository.saveQueue(queue) }
        assertTrue("seeding failed: $result", result is AppResult.Success)
    }

    private companion object {
        const val WARM_UP_MS = 8_000L
    }
}
