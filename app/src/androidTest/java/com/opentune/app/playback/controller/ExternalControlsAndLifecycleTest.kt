package com.opentune.app.playback.controller

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import com.opentune.app.playback.testing.ServiceTestHarness.onMain
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Platform transport (what the notification, lock screen, Bluetooth and headset buttons use),
 * state consistency with Media3, and the controller's connection lifecycle.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ExternalControlsAndLifecycleTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream

    private lateinit var rig: QueueRig

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream).also { it.start() }
    }

    @After
    fun tearDown() = rig.stop()

    private fun dispatch(key: String) = ServiceTestHarness.shell("cmd media_session dispatch $key")

    @Test
    fun platformTransportKeysDriveTheQueueAndTheStateFollows() {
        rig.ok { play(rig.songs("a", "b", "c")) }
        rig.awaitPlaying("a")

        dispatch("next")
        rig.awaitPlaying("b")
        dispatch("previous") // less than 3 s in: back to a
        rig.awaitPlaying("a")
        dispatch("pause")
        rig.await("paused") { !it.isPlaying && !it.playWhenReady }
        dispatch("play")
        rig.awaitPlaying("a")

        rig.assertQueue("a", "b", "c") // transport never changes the queue
    }

    @Test
    fun headsetStyleMediaKeysReachTheService() {
        rig.ok { play(rig.songs("a", "b")) }
        rig.awaitPlaying("a")

        ServiceTestHarness.shell("input keyevent KEYCODE_MEDIA_NEXT")
        rig.awaitPlaying("b")
        ServiceTestHarness.shell("input keyevent KEYCODE_MEDIA_PAUSE")
        rig.await("paused") { !it.isPlaying }
    }

    @Test
    fun controllerStateMatchesWhatMedia3Reports() {
        rig.ok { play(rig.songs("a", "b", "c", "d"), startIndex = 1) }
        rig.awaitPlaying("b")
        rig.ok { move(rig.id("d"), after = null) }
        rig.ok { playNext(rig.songs("x")) }
        rig.ok { remove(rig.id("a")) }
        rig.ok { setShuffle(true) }
        rig.ok { cycleRepeat() }

        val raw = rig.rawController()
        assertTrue(ServiceTestHarness.waitUntil {
            val media3 = onMain { (0 until raw.mediaItemCount).map { raw.getMediaItemAt(it).mediaId } to raw.currentMediaItemIndex }
            media3.first == rig.ids() && media3.second == rig.state.currentIndex
        })
        assertEquals(onMain { raw.shuffleModeEnabled }, rig.state.shuffleEnabled)
        assertEquals(onMain { raw.repeatMode }, rig.state.repeatMode.toMedia3())
        rig.assertQueue("d", "b", "x", "c", current = "b")
    }

    @Test
    fun theControllerReconnectsAfterTheServiceWasStopped() {
        rig.ok { play(rig.songs("a")) }
        rig.awaitPlaying("a")

        rig.disconnect()
        ServiceTestHarness.stopService(null)
        assertEquals(ConnectionStatus.DISCONNECTED, rig.state.connection)

        rig.ok { play(rig.songs("b")) } // a command connects again, which starts the service

        rig.awaitPlaying("b")
        assertEquals(ConnectionStatus.CONNECTED, rig.state.connection)
        rig.assertQueue("b")
    }

    @Test
    fun theConnectionIsReleasedFiveSecondsAfterTheLastCollectorStops() {
        val scope = CoroutineScope(Dispatchers.Default)
        rig.ok { addToQueue(rig.songs("a")) }
        assertEquals(ConnectionStatus.CONNECTED, rig.state.connection)
        rig.stopCollecting()
        scope.launch { controller.state.collect { } } // a second screen comes and goes
        Thread.sleep(500)
        scope.cancel()

        Thread.sleep(3_000)
        assertEquals("released too early", ConnectionStatus.CONNECTED, rig.state.connection)
        assertTrue("not released", ServiceTestHarness.waitUntil(5_000) { rig.state.connection == ConnectionStatus.DISCONNECTED })
    }

    @Test
    fun aCommandWithoutCollectorsConnectsAndReleasesAfterwards() {
        rig.stopCollecting()

        val result = runBlocking { controller.addToQueue(rig.songs("a")) }

        assertTrue(result is AppResult.Success)
        assertEquals(ConnectionStatus.CONNECTED, rig.state.connection)
        assertTrue("not released", ServiceTestHarness.waitUntil(8_000) { rig.state.connection == ConnectionStatus.DISCONNECTED })
    }
}
