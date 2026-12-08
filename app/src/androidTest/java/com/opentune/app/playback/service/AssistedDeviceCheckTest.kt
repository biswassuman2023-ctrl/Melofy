package com.opentune.app.playback.service

import android.os.Build
import android.util.Log
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.player.toMediaItem
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import com.opentune.app.playback.testing.ServiceTestHarness.onMain
import com.opentune.app.playback.testing.TestWav
import com.opentune.app.playback.testing.streamAt
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Assisted manual check, skipped unless run with `-e melofyAssisted true`. Plays a long tone
 * through the real service (scripted provider, no network), sends Melofy to the background, then
 * for `melofyAssistedSeconds` (default 180) logs every play/pause change with its reason under the
 * `MelofyAssisted` tag while a person uses the notification, lock screen, headphones or Bluetooth.
 *
 * Example: `adb shell am instrument -w -e melofyAssisted true -e class
 * com.opentune.app.playback.service.AssistedDeviceCheckTest com.opentune.app.test/com.opentune.app.HiltTestRunner`
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AssistedDeviceCheckTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream
    @Inject lateinit var events: PlaybackServiceEvents

    private val arguments get() = InstrumentationRegistry.getArguments()

    @Test
    fun playInBackgroundWhileSomeoneUsesTheControls() {
        assumeTrue("assisted check not requested", arguments.getString("melofyAssisted") == "true")
        val seconds = arguments.getString("melofyAssistedSeconds")?.toLongOrNull() ?: 180L
        hiltRule.inject()
        upstream.content["https://cdn.test/assisted"] = TestWav.tone(durationMs = 900_000)
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/assisted") }
        log("device api=${Build.VERSION.SDK_INT} model=${Build.MODEL} window=${seconds}s")

        val activity = ActivityScenario.launch(MainActivity::class.java)
        val player = ServiceTestHarness.connect()
        onMain {
            player.addListener(LoggingListener())
            player.setMediaItem(Song(SongId("assisted"), "Melofy check tone", emptyList(), null, null, null, setOf(provider.ref())).toMediaItem())
            player.prepare()
            player.play()
        }
        ServiceTestHarness.shell("input keyevent KEYCODE_HOME")
        log("READY: Melofy is in the background and playing; use the controls now")

        val end = System.currentTimeMillis() + seconds * 1_000
        while (System.currentTimeMillis() < end) {
            Thread.sleep(5_000)
            log(
                "state playing=${onMain { player.isPlaying }} playWhenReady=${onMain { player.playWhenReady }} " +
                    "position=${onMain { player.currentPosition }} foreground=${ServiceTestHarness.isServiceInForeground()} " +
                    "refusedForegroundStarts=${events.foregroundStartFailures.value}",
            )
        }
        log("DONE")
        ServiceTestHarness.stopService(player)
        activity.close()
    }

    private inner class LoggingListener : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
            log("playWhenReady=$playWhenReady reason=${playWhenReadyReason(reason)}")

        override fun onIsPlayingChanged(isPlaying: Boolean) = log("isPlaying=$isPlaying")

        override fun onPlaybackSuppressionReasonChanged(reason: Int) = log("suppression=$reason")

        override fun onPlayerError(error: PlaybackException) = log("error=${error.errorCodeName}")
    }

    private fun playWhenReadyReason(reason: Int) = when (reason) {
        Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "USER_REQUEST"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "AUDIO_FOCUS_LOSS"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "AUDIO_BECOMING_NOISY"
        Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "REMOTE"
        Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "END_OF_MEDIA_ITEM"
        Player.PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG -> "SUPPRESSED_TOO_LONG"
        else -> reason.toString()
    }

    private fun log(message: String) {
        Log.i("MelofyAssisted", message)
    }
}
