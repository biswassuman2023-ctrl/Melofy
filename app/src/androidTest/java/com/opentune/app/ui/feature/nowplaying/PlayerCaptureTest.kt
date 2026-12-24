package com.opentune.app.ui.feature.nowplaying

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.controller.QueueEntry
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.feature.player.PlaybackOrigins
import com.opentune.app.ui.feature.player.PlayingFrom
import com.opentune.app.ui.glass.SpecimenCovers
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.File
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Saves pictures of the full player in the real app, in its important states and both themes, to
 * the app's `files/captures/`, to look at by hand. Skipped unless run with `-e melofyCapture true`.
 * Text size and Android version are the device's own: set them before the run.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlayerCaptureTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository
    @Inject lateinit var origins: PlaybackOrigins

    private val device = InstrumentationRegistry.getInstrumentation()
    private var prefix = ""
    private var occurrence = 0L

    @Test
    fun capturePlayer() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyCapture") == "true")
        hilt.inject()
        // Only this activity is turned (`-e melofyTurned true`), so nothing stays turned afterwards.
        if (InstrumentationRegistry.getArguments().getString("melofyTurned") == "true") {
            composeRule.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(SETTLE_MILLIS)
        }
        val covers = SpecimenCovers(device.targetContext).songs
        val songs = covers.mapIndexed { index, song -> UiFixtures.entry("$index", song.title, song.artist, song.cover) }
        origins.startedFrom(PlayingFrom.Playlist("Late drives"), songs.map { it.songId })
        val tag = InstrumentationRegistry.getArguments().getString("melofyCaptureTag")?.let { "$it-" } ?: ""
        for (theme in listOf(ThemeChoice.DARK, ThemeChoice.LIGHT)) {
            runBlocking { appearance.update { it.copy(theme = theme) } }
            prefix = "player-$tag${theme.name.lowercase()}"
            states(songs)
        }
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.SYSTEM) } }
    }

    private fun states(songs: List<QueueEntry>) {
        val queue = songs.take(4).toTypedArray()
        player.state.value = UiFixtures.paused(*queue)
        settle()
        shoot("00-dock")
        composeRule.onNodeWithContentDescription(dockSong(queue[0])).performClick()
        show("01-paused", UiFixtures.paused(*queue))
        show("02-playing", UiFixtures.playing(*queue))
        show("15-start", UiFixtures.paused(*queue).copy(position = 0.seconds))
        show("16-near-end", UiFixtures.playing(*queue).copy(position = 228.seconds))
        player.state.value = UiFixtures.playing(*queue)
        val line = composeRule.onNodeWithContentDescription(text(R.string.player_position))
        line.performTouchInput { down(center); moveTo(center + Offset(width * 0.1f, 0f)); moveTo(center + Offset(width * 0.2f, 0f)) }
        settle(); shoot("17-dragging")
        line.performTouchInput { cancel() }
        show("03-finding", UiFixtures.playing(*queue).copy(status = PlayerStatus.BUFFERING, isPlaying = false))
        val stopped = UiFixtures.problem(queue[0], ++occurrence, stopped = true)
        show("04-stopped", UiFixtures.paused(*queue).copy(status = PlayerStatus.IDLE, problem = stopped))
        // Its message would lie over the song's name in the pictures that follow.
        val told = text(R.string.message_playback_stopped, queue[0].title)
        composeRule.waitUntil(MESSAGE_GONE_MILLIS) { composeRule.onAllNodesWithText(told).fetchSemanticsNodes().isEmpty() }
        show("05-shuffle-repeat-one", UiFixtures.playing(*queue).copy(shuffleEnabled = true, repeatMode = RepeatMode.ONE))
        show("06-last-song", UiFixtures.playing(*queue, index = queue.lastIndex))
        show("07-unknown-length", UiFixtures.playing(*queue, index = 1).copy(duration = null, position = 75.seconds))
        val long = UiFixtures.entry("long", "A Very Long Song Title That Goes On Well Past The Edge Of The Screen", "An Artist With A Long Name", null)
        show("08-no-cover-long-title", UiFixtures.playing(long, *queue))
        show("09-other-cover", UiFixtures.playing(*songs.toTypedArray(), index = songs.lastIndex - 1))
        player.state.value = UiFixtures.playing(*queue)
        settle()
        composeRule.onNodeWithContentDescription(text(R.string.queue_pane)).performScrollTo().performClick()
        settle(); shoot("13-queue")
        composeRule.onNodeWithContentDescription(text(R.string.queue_pane)).performClick()
        settle()
        composeRule.onNodeWithContentDescription(text(R.string.player_more)).performScrollTo().performClick()
        settle(); shoot("10-more")
        composeRule.onNodeWithText(text(R.string.player_song_details)).performClick()
        settle(); shoot("11-details")
        Espresso.pressBack()
        composeRule.onNodeWithContentDescription(text(R.string.player_more)).performClick()
        composeRule.onNodeWithText(text(R.string.player_clear_queue)).performScrollTo().performClick()
        settle(); shoot("12-clear")
        Espresso.pressBack()
        Espresso.pressBack()
        settle(); shoot("14-closed")
    }

    private fun show(name: String, state: PlaybackState) {
        player.state.value = state
        settle()
        shoot(name)
    }

    private fun dockSong(song: QueueEntry) = "${song.title}, ${song.artistLine}, paused"

    private fun settle() {
        composeRule.waitForIdle()
        Thread.sleep(SETTLE_MILLIS)
    }

    private fun shoot(name: String) {
        val image = generateSequence { device.uiAutomation.takeScreenshot() }.take(TRIES).firstNotNullOf { it }
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "$prefix-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun text(id: Int, vararg args: Any) = composeRule.activity.getString(id, *args)

    private companion object {
        /** For a cover to be read and the colours to fade. */
        const val SETTLE_MILLIS = 2_000L
        const val MESSAGE_GONE_MILLIS = 20_000L

        /** A busy emulator sometimes answers with no picture. */
        const val TRIES = 5
    }
}
