package com.opentune.app.ui.feature.queue

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.hollow
import com.opentune.app.testing.UiFixtures.nightBus
import com.opentune.app.ui.isScreen
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The queue in the real app, over a fake playback service: opening it, Back, removing with Undo. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class QueueInAppTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var playback: FakePlaybackController

    private val rosewater = UiFixtures.entry("rose", "Rosewater", "Idris")

    @Before
    fun setUp() {
        hilt.inject()
        playback.state.value = UiFixtures.paused(nightBus, hollow, rosewater)
        composeRule.waitForIdle()
    }

    @Test
    fun theNextSongOpensTheQueueAndBackGoesQueueThenPlayer() {
        openQueue()
        // The queue covers the player's top part; its controls stay below it.
        composeRule.onNodeWithContentDescription(text(R.string.player_play)).assertIsDisplayed()
        Espresso.pressBack()
        composeRule.onNode(isScreen(text(R.string.queue_pane))).assertDoesNotExist()
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertIsDisplayed()
        Espresso.pressBack()
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertDoesNotExist()
    }

    @Test
    fun pullingTheQueueButtonUpOpensTheQueue() {
        openPlayer()
        composeRule.onNodeWithContentDescription(text(R.string.queue_pane)).performTouchInput { swipeUp(startY = centerY, endY = centerY - 400f) }
        composeRule.onNode(isScreen(text(R.string.queue_pane))).assertIsDisplayed()
    }

    @Test
    fun aRemovedSongCanBeUndoneAndPlaybackNeverHearsOfIt() {
        openQueue()
        act("Rosewater", text(R.string.queue_remove))
        composeRule.onNodeWithText("Removed Rosewater").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.message_undo)).performClick()
        composeRule.onNode(hasText("Rosewater") and hasClickAction()).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(8_000)
        composeRule.waitForIdle()
        assertTrue(playback.commands.none { it.startsWith("remove") })
    }

    @Test
    fun aRemovalWithoutUndoReachesPlaybackOnceItsMessageHasGone() {
        openQueue()
        act("Rosewater", text(R.string.queue_remove))
        composeRule.onNodeWithText("Removed Rosewater").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 15_000) { synchronized(playback.commands) { "remove rose" in playback.commands } }
    }

    @Test
    fun closingTheQueueCompletesARemovalAtOnce() {
        openQueue()
        act("Rosewater", text(R.string.queue_remove))
        // The queue button closes the open queue.
        composeRule.onNodeWithContentDescription(text(R.string.queue_pane)).performClick()
        composeRule.waitForIdle()
        assertTrue("commands: ${playback.commands}", "remove rose" in playback.commands)
    }

    @Test
    fun pressingASongPlaysItAndMovesNameSongs() {
        openQueue()
        composeRule.onNode(hasText("Rosewater") and hasClickAction()).performClick()
        act("Rosewater", text(R.string.queue_move_up))
        composeRule.waitForIdle()
        assertEquals(listOf("skipToQueueItem rose", "move rose after bus"), playback.commands)
    }

    @Test
    fun findASongOpensSearch() {
        playback.state.value = UiFixtures.paused(nightBus, hollow, index = 1)
        openPlayer()
        composeRule.onNodeWithContentDescription(text(R.string.queue_pane)).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.up_next_last)),
        ).performClick()
        composeRule.onNodeWithText(text(R.string.queue_find_song)).performClick()
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertDoesNotExist()
        composeRule.onNode(isScreen(text(R.string.destination_search))).assertIsDisplayed()
    }

    private fun openPlayer() {
        composeRule.onNodeWithContentDescription(dockSong(), substring = true).performClick()
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertIsDisplayed()
    }

    private fun dockSong(): String {
        val current = playback.state.value.currentEntry
        return "${current?.title}, ${current?.artistLine}, paused"
    }

    private fun openQueue() {
        openPlayer()
        composeRule.onNodeWithContentDescription(text(R.string.queue_pane))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Next: Hollow"))
            .performClick()
        composeRule.onNode(isScreen(text(R.string.queue_pane))).assertIsDisplayed()
    }

    private fun act(title: String, label: String) {
        val action = composeRule.onNode(hasText(title) and hasClickAction()).fetchSemanticsNode()
            .config[SemanticsActions.CustomActions].first { it.label == label }
        composeRule.runOnIdle { action.action() }
    }

    private fun text(id: Int) = composeRule.activity.getString(id)
}
