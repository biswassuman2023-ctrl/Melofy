package com.opentune.app.playback.service

import android.os.Build
import android.util.Log
import androidx.media3.session.MediaController
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.MainActivity
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.player.toMediaItem
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.PlaybackTestModule
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import com.opentune.app.playback.testing.ServiceTestHarness.onMain
import com.opentune.app.playback.testing.ServiceTestHarness.shell
import com.opentune.app.playback.testing.ServiceTestHarness.waitUntil
import com.opentune.app.playback.testing.TestWav
import com.opentune.app.playback.testing.streamAt
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The background lifecycle from the Phase 3C plan, in order, on the device it runs on:
 * L1 start while visible, L2 Home, L3 screen off, L4 pause until the foreground timeout,
 * L5 resume before the timeout, L6 resume after it (simulated media key, keyevent, in-app call).
 *
 * L1–L4 are assertions. L5/L6 are measurements: Android doesn't document the outcome, so each
 * is logged under the `MelofyMatrix` tag (playing, foreground, AudioHardening lines, refused
 * foreground starts) and reported separately. The test runner keeps the process alive, so this
 * is not proof of real-world background survival.
 *
 * Android 17 limit (measured 2026-12-08, emulator build CE2A.260420.051.A2): the background-audio
 * restrictions were not applied to the app while it ran under instrumentation, even for a
 * deliberate violation with `cmd audio set-hardening enable|throw`, and Android 17 writes no
 * `AudioHardening` lines to `dumpsys audio`. So on API 37 this test shows the service works, not
 * that it complies; compliance needs a run of the real app without instrumentation.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BackgroundAudioMatrixTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream
    @Inject lateinit var events: PlaybackServiceEvents

    private var controller: MediaController? = null
    private var activity: ActivityScenario<MainActivity>? = null
    private val strictAudioRules = Build.VERSION.SDK_INT >= 37
    private lateinit var hardeningBefore: List<String>

    @Before
    fun setUp() {
        hiltRule.inject()
        hardeningBefore = ServiceTestHarness.audioHardeningLines()
        upstream.content["https://cdn.test/long"] = TestWav.tone(durationMs = 300_000)
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/long") }
    }

    @After
    fun tearDown() {
        wakeAndUnlock()
        ServiceTestHarness.stopService(controller)
        activity?.close()
    }

    @Test
    fun backgroundPlaybackLifecycle() {
        log("device api=${Build.VERSION.SDK_INT} release=${Build.VERSION.RELEASE}")

        // L1: start while Melofy is visible.
        activity = ActivityScenario.launch(MainActivity::class.java)
        val player = ServiceTestHarness.connect().also { controller = it }
        val song = Song(SongId("song-long"), "Long tone", emptyList(), null, null, null, setOf(provider.ref()))
        onMain {
            player.setMediaItem(song.toMediaItem())
            player.prepare()
            player.play()
        }
        assertTrue("L1 not playing", waitUntil(20_000) { onMain { player.isPlaying } })
        assertTrue("L1 not foreground", waitUntil { ServiceTestHarness.isServiceInForeground() })
        assertPlayingCleanly("L1 visible start", player)

        // L2: Home.
        shell("input keyevent KEYCODE_HOME")
        assertPlayingCleanly("L2 home", player)

        // L3: screen off.
        shell("input keyevent KEYCODE_SLEEP")
        assertPlayingCleanly("L3 screen off", player)
        wakeAndUnlock()

        // L5: pause and resume from the app's own controller before the foreground timeout.
        onMain { player.pause() }
        Thread.sleep(500)
        onMain { player.play() }
        measure("L5 resume before timeout (in-app controller, app in background)", player)

        // L4: pause until the foreground timeout passes.
        pauseUntilForegroundEnds("L4 pause", player)

        // L6: resume after the timeout, three ways.
        shell("cmd media_session dispatch play")
        measure("L6a resume after timeout (cmd media_session dispatch play)", player)
        pauseUntilForegroundEnds("L6a re-pause", player)

        shell("input keyevent KEYCODE_MEDIA_PLAY")
        measure("L6b resume after timeout (input keyevent KEYCODE_MEDIA_PLAY)", player)
        pauseUntilForegroundEnds("L6b re-pause", player)

        onMain { player.play() }
        measure("L6c resume after timeout (in-app controller, app in background)", player)
    }

    private fun assertPlayingCleanly(step: String, player: MediaController) {
        val before = onMain { player.currentPosition }
        Thread.sleep(3_000)
        val after = onMain { player.currentPosition }
        val hardening = ServiceTestHarness.newSince(hardeningBefore)
        log("$step: playing=${onMain { player.isPlaying }} position=$before->$after foreground=${ServiceTestHarness.isServiceInForeground()} hardening=$hardening")
        assertTrue("$step: not playing", onMain { player.isPlaying })
        assertTrue("$step: position did not advance ($before -> $after)", after > before)
        assertTrue("$step: not foreground", ServiceTestHarness.isServiceInForeground())
        if (strictAudioRules) assertEquals("$step: AudioHardening reported", emptyList<String>(), hardening)
        assertEquals("$step: refused foreground start", 0, events.foregroundStartFailures.value)
    }

    private fun pauseUntilForegroundEnds(step: String, player: MediaController) {
        onMain { player.pause() }
        val left = waitUntil(PlaybackTestModule.TEST_FOREGROUND_TIMEOUT_MS + 10_000) { !ServiceTestHarness.isServiceInForeground() }
        log("$step: left foreground=$left")
        assertTrue("$step: still foreground after the timeout", left)
    }

    private fun measure(step: String, player: MediaController) {
        val started = waitUntil(5_000) { onMain { player.isPlaying } }
        val before = onMain { player.currentPosition }
        Thread.sleep(2_000)
        log(
            "$step: playing=$started->${onMain { player.isPlaying }} position=$before->${onMain { player.currentPosition }} " +
                "foreground=${ServiceTestHarness.isServiceInForeground()} error=${onMain { player.playerError?.errorCodeName }} " +
                "refusedForegroundStarts=${events.foregroundStartFailures.value} hardening=${ServiceTestHarness.newSince(hardeningBefore)}",
        )
    }

    private fun wakeAndUnlock() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
    }

    private fun log(message: String) = Log.i("MelofyMatrix", message)
}
