package com.opentune.app.ui.feature.queue

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.ui.components.HANDLE_TAG_PREFIX
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.QueueEntry
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.glass.SpecimenCovers
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Saves pictures of the queue in the real app, in its important states and both themes, to the
 * app's `files/captures/`. Skipped unless run with `-e melofyCapture true` (optional
 * `-e melofyCaptureTag <name>` in the file names). Text size and Android version are the device's own.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class QueueCaptureTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository

    private val device = InstrumentationRegistry.getInstrumentation()
    private var prefix = ""

    @Test
    fun captureQueue() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyCapture") == "true")
        hilt.inject()
        val covers = SpecimenCovers(device.targetContext).songs
        val songs = covers.mapIndexed { index, song -> UiFixtures.entry("s$index", song.title, song.artist, song.cover) }
        val tag = InstrumentationRegistry.getArguments().getString("melofyCaptureTag")?.let { "$it-" } ?: ""
        for (theme in listOf(ThemeChoice.DARK, ThemeChoice.LIGHT)) {
            runBlocking { appearance.update { it.copy(theme = theme) } }
            prefix = "queue-$tag${theme.name.lowercase()}"
            states(songs)
        }
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.SYSTEM) } }
    }

    private fun states(songs: List<QueueEntry>) {
        val all = songs.toTypedArray()
        val today = UiFixtures.playing(*all, index = 1)
        player.state.value = today
        settle()
        composeRule.onNodeWithContentDescription(dockSong(songs[1]), substring = true).performClick()
        settle()
        composeRule.onNodeWithContentDescription(text(R.string.queue_pane)).performScrollTo().performClick()
        settle(); shoot("00-today")

        // In landscape the sheet shows fewer rows: bring the row into view first.
        scrollTo(hasText(songs[3].title) and hasClickAction())
        val handle = composeRule.onNodeWithTag(HANDLE_TAG_PREFIX + songs[3].songId.value, useUnmergedTree = true)
        handle.performTouchInput {
            down(center)
            repeat(12) { moveBy(Offset(0f, 10f)) }
        }
        settle(); shoot("01-lifted")
        handle.performTouchInput { up() }
        player.state.value = today
        settle()

        act(songs[4].title, text(R.string.queue_remove))
        settle(); shoot("02-removed-undo")
        composeRule.onNodeWithText(text(R.string.message_undo)).performClick()
        settle()

        composeRule.onNode(hasText(songs[4].title) and hasClickAction()).performTouchInput { longClick() }
        settle(); shoot("03-menu")
        Espresso.pressBack()

        composeRule.onNodeWithContentDescription(text(R.string.queue_options)).performClick()
        composeRule.onNodeWithText(text(R.string.player_clear_queue)).performClick()
        settle(); shoot("04-clear")
        Espresso.pressBack()

        show("05-shuffled", today.copy(shuffleEnabled = true))
        show("06-last-song", UiFixtures.playing(*all, index = all.lastIndex))
        show("07-repeat-all-end", UiFixtures.playing(*all, index = all.lastIndex).copy(repeatMode = RepeatMode.ALL))
        show("08-only-song", UiFixtures.playing(songs[0]))
        player.state.value = today
        settle()
        show("09-reconnecting", PlaybackState(connection = ConnectionStatus.CONNECTING))
        player.state.value = today
        settle()
        Espresso.pressBack()
        settle(); shoot("10-player-with-queue-button")
        Espresso.pressBack()
        settle()
    }

    private fun show(name: String, state: PlaybackState) {
        player.state.value = state
        settle()
        shoot(name)
    }

    private fun act(title: String, label: String) {
        scrollTo(hasText(title) and hasClickAction())
        val action = composeRule.onNode(hasText(title) and hasClickAction()).fetchSemanticsNode()
            .config[SemanticsActions.CustomActions].first { it.label == label }
        composeRule.runOnIdle { action.action() }
    }

    private fun scrollTo(row: SemanticsMatcher) {
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(row)
        composeRule.waitForIdle()
    }

    private fun dockSong(song: QueueEntry) = "${song.title}, ${song.artistLine}"

    private fun settle() {
        composeRule.waitForIdle()
        Thread.sleep(SETTLE_MILLIS)
    }

    private fun shoot(name: String) {
        val image = generateSequence { device.uiAutomation.takeScreenshot() }.take(TRIES).firstNotNullOf { it }
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "$prefix-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun text(id: Int) = composeRule.activity.getString(id)

    private companion object {
        const val SETTLE_MILLIS = 2_000L
        const val TRIES = 5
    }
}
