package com.opentune.app.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.LayoutDirection
import androidx.compose.ui.test.then
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.domain.model.SongId
import com.opentune.app.ui.feature.player.PlayerSong
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.isSearchTab
import com.opentune.app.ui.isTab
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppShellTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val song = PlayerSong(SongId("bus"), "Night Bus Home", "Low Signal", coverUrl = null)
    private val messages = SnackbarHostState()
    private var player by mutableStateOf(PlayerUiState(song))
    private var keyboard by mutableStateOf(false)
    private val dock get() = composeRule.onNodeWithTag(DOCK_TAG).getUnclippedBoundsInRoot()
    private val room get() = composeRule.onNodeWithTag(ROOM).getUnclippedBoundsInRoot()
    private val window get() = composeRule.onNodeWithTag(WINDOW).getUnclippedBoundsInRoot()

    @Test
    fun onAPhoneTheTabsAreInTheDock() {
        composeRule.setContent { Shell() }
        val tabs = tabs()
        assertTrue("$tabs aren't side by side", tabs[0].right <= tabs[1].left && tabs[1].right <= tabs[2].left)
        assertTrue("$tabs aren't in $dock", tabs.all { it.top >= dock.top && it.bottom <= dock.bottom })
        assertNear(12f, (dock.left - window.left).value)
        assertNear(12f, (window.right - dock.right).value)
    }

    @Test
    fun screensAreGivenTheRoomAboveTheDock() {
        composeRule.setContent { Shell() }
        assertNear(24f, (dock.top - room.bottom).value)
        player = PlayerUiState()
        assertNear(24f, (dock.top - room.bottom).value)
    }

    @Test
    fun inAWideWindowTheTabsAreAtTheSideAndTheSongStaysBelow() {
        composeRule.setContent { Wide { Shell() } }
        val tabs = tabs()
        assertTrue("$tabs aren't one above another", tabs[0].bottom <= tabs[1].top && tabs[1].bottom <= tabs[2].top)
        assertTrue("$tabs are under the screen $room", tabs.all { it.right <= room.left })
        assertTrue("$dock is too wide", dock.width <= 561.dp)
        assertTrue("$dock covers the tabs", dock.left >= tabs[0].right)
    }

    @Test
    fun inAWideWindowWithNothingQueuedThereIsNoDock() {
        player = PlayerUiState()
        composeRule.setContent { Wide { Shell() } }
        assertEquals(5, tabs().size)
        composeRule.onAllNodesWithTag(DOCK_TAG).assertCountEquals(0)
    }

    @Test
    fun inATurnedWindowTheDockIsCompact() {
        composeRule.setContent { Wide { Shell() } }
        // The song's capsule alone: a 52 dp row, the 6 dp rod and 4 dp of glass under it.
        assertNear(62f, dock.height.value)
        assertNear(24f, (dock.top - room.bottom).value)
        val play = composeRule.onNodeWithContentDescription("Play").getUnclippedBoundsInRoot()
        assertNear(48f, play.height.value)
        assertNear(48f, play.width.value)
        assertTrue("$play isn't in $dock", play.top >= dock.top && play.bottom <= dock.bottom)
        composeRule.onNodeWithText("Night Bus Home", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Low Signal", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun aWideButUprightWindowHasTheSongsCapsuleAlone() {
        composeRule.setContent { Sized(DpSize(700.dp, 1000.dp)) { Shell() } }
        assertNear(62f, dock.height.value)
        assertNear(24f, (dock.top - room.bottom).value)
    }

    @Test
    fun inAWideWindowTheRailHoldsTheFiveTabsWithSettingsLast() {
        composeRule.setContent { Wide { Shell() } }
        val tabs = tabs()
        assertEquals(5, tabs.size)
        val settings = composeRule.onNode(isTab("Settings")).getUnclippedBoundsInRoot()
        assertTrue("$settings isn't the last of the rail", tabs.all { it.top <= settings.top })
    }

    @Test
    fun aTurnedWindowTooNarrowForTheRailKeepsItsTabsUnderTheCompactSong() {
        composeRule.setContent { Sized(DpSize(560.dp, 320.dp)) { Shell() } }
        val tabs = tabs()
        assertTrue("$tabs aren't in $dock", tabs.all { it.top >= dock.top && it.bottom <= dock.bottom })
        // The song's capsule (52 + the 6 dp rod + 4), 8 dp, then the 64 dp tab bar.
        assertNear(130f, dock.height.value)
    }

    @Test
    fun rightToLeftTheTurnedWindowsRailIsAtTheRightAndTheDockClearOfIt() {
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(860.dp, 420.dp)) then
                    DeviceConfigurationOverride.LayoutDirection(androidx.compose.ui.unit.LayoutDirection.Rtl),
            ) { Shell() }
        }
        val tabs = tabs()
        assertTrue("$tabs aren't at the right", tabs.all { it.left >= window.left + window.width / 2 })
        assertTrue("$dock covers the tabs", dock.right <= tabs[0].left)
        assertTrue("$tabs are under the screen $room", tabs.all { it.left >= room.right })
        assertNear(62f, dock.height.value)
    }

    @Test
    fun inATurnedWindowAMessageShowsAboveTheCompactDock() {
        composeRule.setContent { Wide { Shell() } }
        tell("Couldn’t play Hollow. Skipped.")
        composeRule.waitForIdle()
        val message = composeRule.onNodeWithText("Couldn’t play Hollow. Skipped.").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$message covers $dock", message.bottom <= dock.top)
    }

    @Test
    fun theDockMakesWayForTheKeyboard() {
        composeRule.setContent { Shell() }
        keyboard = true
        composeRule.onAllNodesWithTag(DOCK_TAG).assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Play").assertCountEquals(0)
        keyboard = false
        composeRule.onNodeWithTag(DOCK_TAG).assertIsDisplayed()
    }

    @Test
    fun aMessageShowsAboveTheDockForAWhile() {
        composeRule.setContent { Shell() }
        tell("Couldn’t play Hollow. Skipped.")
        composeRule.waitForIdle()
        val message = composeRule.onNodeWithText("Couldn’t play Hollow. Skipped.").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$message covers $dock", message.bottom <= dock.top)
        composeRule.waitUntil(12_000) { messages.currentSnackbarData == null }
    }

    @Test
    fun aMessageCanOfferToUndo() {
        composeRule.setContent { Shell() }
        var result: SnackbarResult? = null
        tell("Removed Hollow.", action = "Undo") { result = it }
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil { result != null }
        assertEquals(SnackbarResult.ActionPerformed, result)
    }

    private fun tell(text: String, action: String? = null, after: (SnackbarResult) -> Unit = {}) {
        CoroutineScope(Dispatchers.Main).launch {
            after(messages.showSnackbar(text, action, duration = if (action == null) SnackbarDuration.Short else SnackbarDuration.Long))
        }
        composeRule.waitUntil { messages.currentSnackbarData != null }
    }

    private fun tabs(): List<DpRect> = TopLevelDestination.entries.map {
        composeRule.onNode(isTab(composeRule.activity.getString(it.labelRes))).getUnclippedBoundsInRoot()
    }

    private fun assertNear(expected: Float, actual: Float) = assertEquals(expected, actual, 1f)

    @Composable
    private fun Wide(content: @Composable () -> Unit) = Sized(DpSize(860.dp, 420.dp), content)

    @Composable
    private fun Sized(size: DpSize, content: @Composable () -> Unit) =
        DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size), content)

    @Composable
    private fun Shell() = OpenTuneTheme(darkTheme = true) {
        AppShell(
            player = player,
            progress = { 0.4f },
            light = null,
            tab = TopLevelDestination.HOME,
            actions = DockActions({}, {}, {}),
            messages = messages,
            modifier = Modifier.testTag(WINDOW),
            keyboardOpen = keyboard,
        ) { padding: PaddingValues -> Box(Modifier.fillMaxSize().padding(padding).testTag(ROOM)) }
    }

    private companion object {
        const val ROOM = "room"
        const val WINDOW = "window"
    }
}
