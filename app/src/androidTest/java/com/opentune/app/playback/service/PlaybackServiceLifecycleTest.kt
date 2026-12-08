package com.opentune.app.playback.service

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.MainActivity
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.player.toMediaItem
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import com.opentune.app.playback.testing.ServiceTestHarness.context
import com.opentune.app.playback.testing.ServiceTestHarness.onMain
import com.opentune.app.playback.testing.ServiceTestHarness.waitUntil
import com.opentune.app.playback.testing.TestWav
import com.opentune.app.playback.testing.streamAt
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The real service and session, with the scripted provider and fake HTTP source from Hilt. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlaybackServiceLifecycleTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream
    @Inject lateinit var events: PlaybackServiceEvents

    private var controller: MediaController? = null
    private var activity: ActivityScenario<MainActivity>? = null
    private lateinit var song: Song

    @Before
    fun setUp() {
        hiltRule.inject()
        song = Song(SongId("song-a"), "Tone", emptyList(), null, null, null, setOf(provider.ref()))
        upstream.content["https://cdn.test/tone"] = TestWav.tone(durationMs = 30_000)
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/tone") }
    }

    @After
    fun tearDown() {
        ServiceTestHarness.stopService(controller)
        activity?.close()
    }

    private fun startPlayingFromVisibleApp(): MediaController {
        activity = ActivityScenario.launch(MainActivity::class.java)
        val connected = ServiceTestHarness.connect().also { controller = it }
        onMain {
            connected.setMediaItem(song.toMediaItem())
            connected.prepare()
            connected.play()
        }
        assertTrue(
            "not playing: ${onMain { "state=${connected.playbackState} error=${connected.playerError} items=${connected.mediaItemCount} pwr=${connected.playWhenReady}" }} resolves=${provider.resolveCount} opens=${upstream.openedSpecs.size}",
            waitUntil(20_000) { onMain { connected.isPlaying } },
        )
        return connected
    }

    @Test
    fun connectingCreatesSessionAndStoppingDestroysService() {
        val connected = ServiceTestHarness.connect().also { controller = it }

        assertTrue(onMain { connected.isConnected })
        assertTrue(ServiceTestHarness.isServiceRunning())
        assertTrue(onMain { connected.availableCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS) })

        ServiceTestHarness.stopService(connected)
        controller = null
        assertTrue(!ServiceTestHarness.isServiceRunning())
    }

    @Test
    fun playingRunsInForegroundWithMediaNotification() {
        val connected = startPlayingFromVisibleApp()

        assertTrue("not foreground:\n${ServiceTestHarness.serviceRecord()}", waitUntil { ServiceTestHarness.isServiceInForeground() })
        assertNotNull("no media notification", ServiceTestHarness.mediaNotification())
        assertEquals("song-a", onMain { connected.currentMediaItem?.mediaId })
        assertEquals(1, provider.resolveCount)
        assertEquals(0, events.foregroundStartFailures.value)
    }

    @Test
    fun pausingLeavesForegroundAfterTheTimeout() {
        val connected = startPlayingFromVisibleApp()
        assertTrue(waitUntil { ServiceTestHarness.isServiceInForeground() })

        onMain { connected.pause() }

        assertTrue("left foreground before the timeout", ServiceTestHarness.isServiceInForeground())
        assertTrue("still foreground after the timeout", waitUntil(15_000) { !ServiceTestHarness.isServiceInForeground() })
    }

    @Test
    fun nonSongItemsFromOwnControllerAreNotPlayed() {
        val connected = ServiceTestHarness.connect().also { controller = it }

        onMain { connected.setMediaItem(MediaItem.fromUri("https://example.com/a.mp3")) }
        Thread.sleep(1_000)

        assertEquals(0, onMain { connected.mediaItemCount })
        assertTrue(upstream.openedSpecs.isEmpty())
    }

    @Test
    fun transientFocusLossPausesAndPlaybackResumesAfterwards() {
        val connected = startPlayingFromVisibleApp()
        val audioManager = context.getSystemService(AudioManager::class.java)
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).build())
            .build()

        assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, audioManager.requestAudioFocus(request))
        assertTrue("not suppressed", waitUntil {
            onMain { connected.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS }
        })
        assertTrue(onMain { connected.playWhenReady })

        audioManager.abandonAudioFocusRequest(request)
        assertTrue("did not resume", waitUntil { onMain { connected.isPlaying } })
    }

    @Test
    fun stoppingServiceWhileResolvingCancelsProviderCall() {
        val started = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        provider.onResolve = { _, _ ->
            started.countDown()
            try {
                awaitCancellation()
            } finally {
                cancelled.countDown()
            }
        }
        val connected = ServiceTestHarness.connect().also { controller = it }
        onMain {
            connected.setMediaItem(song.toMediaItem())
            connected.prepare()
        }
        assertTrue(started.await(10, TimeUnit.SECONDS))

        ServiceTestHarness.stopService(connected)
        controller = null

        assertTrue("provider call not cancelled", cancelled.await(10, TimeUnit.SECONDS))
        assertTrue(upstream.openedSpecs.isEmpty())
    }
}
