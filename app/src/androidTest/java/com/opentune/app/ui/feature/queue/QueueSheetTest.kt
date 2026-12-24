package com.opentune.app.ui.feature.queue

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.ui.components.HANDLE_TAG_PREFIX
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The queue sheet, drawn from plain values: every row action, state and dialog. */
@RunWith(AndroidJUnit4::class)
class QueueSheetTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun song(id: String, title: String) = QueueSong(SongId(id), title, "Artist $id", null, 4.minutes)
    private val first = song("a", "Amber")
    private val now = song("b", "Night Bus Home")
    private val hollow = song("c", "Hollow")
    private val rosewater = song("d", "Rosewater")
    private val tide = song("e", "Low Tide")
    private val today = QueueUiState(current = now, earlier = listOf(first), upcoming = listOf(hollow, rosewater, tide), songs = 5)
    private var queue by mutableStateOf(today)
    private var closed = false
    private val done = mutableListOf<String>()

    private val actions = QueueActions(
        onPlay = { done += "play ${it.id}" },
        onPlayNext = { done += "next ${it.id}" },
        onMove = { move, _ -> done += "move ${move.song} after ${move.after}" },
        onRemove = { done += "remove ${it.id}" },
        onShuffle = { done += "shuffle" },
        onRepeat = { done += "repeat" },
        onClearQueue = { done += "clear" },
        onFindSong = { done += "find" },
        onLeave = { done += "leave" },
    )

    @Test
    fun theSheetShowsThePlayingSongAndTheSongsToCome() {
        show()
        composeRule.onNodeWithText("Night Bus Home").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.queue_heading)).assertIsDisplayed()
        composeRule.onNodeWithText("Hollow").assertIsDisplayed()
        composeRule.onNodeWithText("Low Tide").assertIsDisplayed()
    }

    @Test
    fun earlierSongsAreAboveAndSaySo() {
        show()
        row("Amber").performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.queue_earlier)))
    }

    @Test
    fun pressingASongPlaysIt() {
        show()
        row("Rosewater").performClick()
        assertEquals(listOf("play d"), done)
    }

    @Test
    fun talkBackHasTheMenusFourActionsAndTheyNameSongs() {
        show()
        assertEquals(listOf("Play next", "Move up", "Move down", "Remove from queue"), actionsOf("Rosewater"))
        act("Rosewater", "Play next")
        act("Rosewater", "Move up")
        act("Rosewater", "Move down")
        act("Rosewater", "Remove from queue")
        assertEquals(listOf("next d", "move d after b", "move d after e", "remove d"), done)
    }

    @Test
    fun theEndsOfAPartOfferOnlyWhatTheyCanDo() {
        show()
        // The song already next can't be put next, nor moved up past the playing song.
        assertEquals(listOf("Move down", "Remove from queue"), actionsOf("Hollow"))
        assertEquals(listOf("Play next", "Move up", "Remove from queue"), actionsOf("Low Tide"))
        // An earlier song moves only among the earlier ones; alone there, it can't move.
        assertEquals(listOf("Play next", "Remove from queue"), actionsOf("Amber"))
    }

    @Test
    fun whileShuffledHandlesGiveWayToAMenuAndTheSheetSaysWhy() {
        show(today.copy(shuffled = true, earlier = emptyList(), upcoming = listOf(first, hollow, rosewater, tide)))
        composeRule.onNodeWithText(text(R.string.queue_heading)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.queue_shuffled_note)).assertIsDisplayed()
        assertEquals(listOf("Play now", "Remove from queue"), actionsOf("Hollow"))
        composeRule.onNodeWithContentDescription("More for Hollow").performClick()
        composeRule.onNodeWithText("Play now").performClick()
        assertEquals(listOf("play c"), done)
    }

    @Test
    fun aRowsMenuDoesWhatDraggingDoes() {
        show(today.copy(shuffled = true, earlier = emptyList()))
        composeRule.onNodeWithContentDescription("More for Rosewater").performClick()
        composeRule.onNodeWithText(text(R.string.queue_remove)).performClick()
        assertEquals(listOf("remove d"), done)
    }

    @Test
    fun holdingARowOpensItsMenu() {
        show()
        row("Rosewater").performTouchInput { longClick() }
        composeRule.onNodeWithText(text(R.string.queue_move_down)).performClick()
        assertEquals(listOf("move d after e"), done)
    }

    @Test
    fun swipingASongTowardsTheStartRemovesIt() {
        show()
        row("Rosewater").performTouchInput { swipeLeft(startX = centerX + width / 4f, endX = left + width / 20f) }
        composeRule.waitForIdle()
        assertEquals(listOf("remove d"), done)
    }

    @Test
    fun draggingTheHandleMovesTheSong() {
        show()
        composeRule.onNodeWithTag(HANDLE_TAG_PREFIX + "c", useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(30) { moveBy(androidx.compose.ui.geometry.Offset(0f, 8f)) }
            repeat(30) { moveBy(androidx.compose.ui.geometry.Offset(0f, 8f)) }
            up()
        }
        composeRule.waitForIdle()
        assertTrue("moves: $done", done.single().startsWith("move c after "))
    }

    @Test
    fun clearingAsksFirstWithKeepAndClear() {
        show()
        composeRule.onNodeWithContentDescription(text(R.string.queue_options)).performClick()
        composeRule.onNodeWithText(text(R.string.player_clear_queue)).performClick()
        composeRule.onNodeWithText("Clear 5 songs?").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.queue_keep)).performClick()
        composeRule.onAllNodesWithText("Clear 5 songs?").assertCountEquals(0)
        composeRule.onNodeWithContentDescription(text(R.string.queue_options)).performClick()
        composeRule.onNodeWithText(text(R.string.player_clear_queue)).performClick()
        composeRule.onNodeWithText(text(R.string.clear_queue_confirm)).performClick()
        assertEquals(listOf("clear"), done)
    }

    @Test
    fun songsThatBecomeEarlierAreAllDimmed() {
        // From shuffled (nothing earlier) to the last song, as the capture test goes: every other song is now earlier.
        show(today.copy(shuffled = true, earlier = emptyList(), upcoming = listOf(first, hollow, rosewater, tide)))
        val full = row("Hollow").captureToImage().toPixelMap().brightest()
        queue = today.copy(current = tide, earlier = listOf(first, now, hollow, rosewater), upcoming = emptyList())
        composeRule.waitForIdle()
        for (title in listOf("Amber", "Night Bus Home", "Hollow", "Rosewater")) {
            row(title).performScrollTo()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.queue_earlier)))
            composeRule.waitForIdle()
            val drawn = row(title).captureToImage().toPixelMap().brightest()
            assertTrue("$title is drawn at $drawn; a song to come at $full", drawn < full * 0.85f)
        }
    }

    @Test
    fun theLastSongSaysSoAndOffersSearch() {
        show(today.copy(upcoming = emptyList(), songs = 2))
        composeRule.onNodeWithText(text(R.string.queue_last_song_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.queue_find_song)).performClick()
        assertEquals(listOf("find"), done)
    }

    @Test
    fun withRepeatTheQueueSaysItStartsAgain() {
        show(today.copy(upcoming = emptyList(), repeat = RepeatMode.ALL, songs = 2))
        composeRule.onAllNodesWithText(text(R.string.queue_last_song_title)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.queue_starts_again)).assertIsDisplayed()
    }

    @Test
    fun whileReconnectingTheSheetSaysSoAndNothingMoves() {
        show(today.copy(status = QueueStatus.CONNECTING))
        composeRule.onNodeWithText(text(R.string.queue_reconnecting)).assertIsDisplayed()
        assertEquals(listOf("Play next", "Remove from queue"), actionsOf("Rosewater"))
    }

    @Test
    fun theHeadShowsWhatTheQueueIsGivenForThePlayingSong() {
        show()
        // The player gives the head its star and More; shuffle and repeat stay at the player's foot.
        composeRule.onNodeWithText("Night Bus Home").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Head end").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(text(R.string.player_shuffle)).assertCountEquals(0)
    }

    @Test
    fun backClosesTheQueue() {
        show()
        Espresso.pressBack()
        assertTrue(closed)
    }

    @Test
    fun goingAwayCompletesAWaitingRemoval() {
        var shown by mutableStateOf(true)
        composeRule.setContent { OpenTuneTheme(darkTheme = true) { if (shown) Sheet() } }
        composeRule.runOnIdle { shown = false }
        composeRule.waitForIdle()
        assertEquals(listOf("leave"), done)
    }

    @Test
    fun withVeryLargeTextEverySongCanStillBeReached() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                OpenTuneTheme(darkTheme = true) { Sheet() }
            }
        }
        row("Low Tide").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.queue_heading)).assertExists()
    }

    @Test
    fun withLessMotionEverythingStillWorks() {
        show(effects = EffectsPolicy(lessMotion = true))
        act("Rosewater", "Move down")
        row("Hollow").performTouchInput { swipeLeft(startX = centerX + width / 4f, endX = left + width / 20f) }
        composeRule.waitForIdle()
        assertEquals(listOf("move d after e", "remove c"), done)
    }

    private fun show(first: QueueUiState = today, effects: EffectsPolicy = EffectsPolicy()) {
        queue = first
        composeRule.setContent { OpenTuneTheme(darkTheme = true, effects = effects) { Sheet() } }
    }

    @Composable
    private fun Sheet() = Box(Modifier.background(OpenTuneTheme.colors.field)) {
        // In the app the sheet lies over the player's own light; here a plain field stands in for it.
        QueueSheet(queue, actions, onClose = { closed = true }) {
            Box(Modifier.size(48.dp).semantics { contentDescription = "Head end" })
        }
    }

    private fun text(id: Int) = composeRule.activity.getString(id)

    /** The brightest pixel's luminance: a row's white title, as dimmed as the row is. */
    private fun PixelMap.brightest(): Float {
        var most = 0f
        for (x in 0 until width) for (y in 0 until height) most = maxOf(most, this[x, y].luminance())
        return most
    }

    private fun row(title: String): SemanticsNodeInteraction =
        composeRule.onNode(hasText(title) and hasClickAction())

    private fun actionsOf(title: String): List<String> =
        row(title).performScrollTo().fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }

    private fun act(title: String, label: String) {
        val action = row(title).performScrollTo().fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }
        composeRule.runOnIdle { action.action() }
    }
}
