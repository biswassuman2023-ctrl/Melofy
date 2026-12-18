package com.opentune.app.ui.feature.nowplaying

import android.os.Build
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.testing.FakeAudioOutput
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.shell.DOCK_TAG
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The player in the real app, over a fake playback service: opening, closing and leaving it. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlayerInAppTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var playback: FakePlaybackController

    @Inject
    lateinit var output: FakeAudioOutput

    @Before
    fun setUp() {
        hilt.inject()
        playback.state.value = UiFixtures.paused()
        composeRule.waitForIdle()
    }

    @Test
    fun theDockOpensThePlayerAndBackClosesIt() {
        openFromDock()
        // Behind the open player, TalkBack finds nothing else.
        composeRule.onNode(isScreen(text(R.string.destination_home))).assertDoesNotExist()
        Espresso.pressBack()
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertDoesNotExist()
        composeRule.onNode(isScreen(text(R.string.destination_home))).assertIsDisplayed()
    }

    @Test
    fun closeShrinksItBackIntoTheDock() {
        openFromDock()
        composeRule.onNodeWithContentDescription(text(R.string.player_close)).performClick()
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertDoesNotExist()
        composeRule.onNodeWithTag(DOCK_TAG).assertIsDisplayed()
    }

    @Test
    fun aFingerPullsItUpAndDraggingTheCoverDownPutsItBack() {
        composeRule.onNodeWithContentDescription("Night Bus Home, Low Signal, paused").performTouchInput { swipeUp() }
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertIsDisplayed()
        composeRule.onNode(isScreen(text(R.string.player_pane))).performTouchInput {
            swipeDown(startY = height * 0.1f, endY = height * 0.6f)
        }
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertDoesNotExist()
    }

    @Test
    fun itReachesTheRealPlayer() {
        openFromDock()
        composeRule.onNodeWithContentDescription(text(R.string.player_play)).performClick()
        composeRule.onNodeWithContentDescription(text(R.string.player_previous)).performClick()
        val hasButton = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        if (hasButton) {
            composeRule.onNodeWithContentDescription("Playing on This phone. Change device").performClick()
        } else {
            composeRule.onAllNodesWithContentDescription("Change device", substring = true).assertCountEquals(0)
        }
        composeRule.waitForIdle()
        assertEquals(listOf("playPause", "skipToPrevious"), playback.commands)
        assertEquals(if (hasButton) 1 else 0, output.pickersOpened)
    }

    @Test
    fun clearingTheQueueStopsTheMusicAndReturnsHome() {
        composeRule.onNode(com.opentune.app.ui.isSearchButton(text(R.string.destination_search))).performClick()
        openFromDock()
        composeRule.onNodeWithContentDescription(text(R.string.player_more)).performClick()
        composeRule.onNodeWithText(text(R.string.player_clear_queue)).performClick()
        composeRule.onNodeWithText(text(R.string.clear_queue_confirm)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("clearQueue"), playback.commands)
        playback.state.value = UiFixtures.nothingQueued()
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertDoesNotExist()
        composeRule.onNode(isScreen(text(R.string.destination_home))).assertIsDisplayed()
    }

    @Test
    fun searchingForTheArtistOpensSearchWithTheirName() {
        openFromDock()
        composeRule.onNodeWithContentDescription(text(R.string.player_more)).performClick()
        composeRule.onNodeWithText("Search for Low Signal").performClick()
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertDoesNotExist()
        composeRule.onNode(isScreen(text(R.string.destination_search))).assertIsDisplayed()
        // The field, not the dock's artist line.
        composeRule.onNode(hasSetTextAction() and hasText("Low Signal")).assertIsDisplayed()
    }

    @Test
    fun thePlayerClosesWhenTheQueueEmptiesElsewhere() {
        openFromDock()
        playback.state.value = UiFixtures.nothingQueued()
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertDoesNotExist()
        composeRule.onAllNodesWithTag(DOCK_TAG).assertCountEquals(1)
    }

    private fun openFromDock() {
        composeRule.onNodeWithContentDescription("Night Bus Home, Low Signal, paused").performClick()
        composeRule.onNode(isScreen(text(R.string.player_pane))).assertIsDisplayed()
    }

    private fun text(id: Int) = composeRule.activity.getString(id)
}
