package com.opentune.app.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.domain.model.SongId
import com.opentune.app.ui.feature.player.PlayerActivity
import com.opentune.app.ui.feature.player.PlayerSong
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DockTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val song = PlayerSong(SongId("bus"), "Night Bus Home", "Low Signal", coverUrl = null)
    private val other = PlayerSong(SongId("hollow"), "Hollow", "Idris", coverUrl = null)
    private var player by mutableStateOf(PlayerUiState())
    private var opens = false
    private val pressed = mutableListOf<String>()
    private var searching by mutableStateOf(false)
    private val dock get() = composeRule.onNodeWithTag(DOCK)
    private val songCapsule get() = composeRule.onNodeWithTag(DOCK_SONG_TAG)

    @Test
    fun itIsOnlyAsHighAsItMustBe() {
        show(PlayerUiState())
        dock.assertHeightIsEqualTo(64.dp)
        player = PlayerUiState(song)
        // The song's capsule, 8 above the tab bar.
        songCapsule.assertHeightIsEqualTo(SongCapsule)
        dock.assertHeightIsEqualTo(SongCapsule + 8.dp + 64.dp)
        player = PlayerUiState()
        dock.assertHeightIsEqualTo(64.dp)
    }

    @Test
    fun searchIsARoundButtonBesideTheTabs() {
        show(PlayerUiState(song))
        val search = composeRule.onNode(hasContentDescription("Search") and hasClickAction())
        search.assertHeightIsEqualTo(56.dp).assertWidthIsEqualTo(56.dp).assertIsNotSelected().performClick()
        assertEquals(listOf("search"), pressed)
        val bar = composeRule.onNode(hasText("Home") and isSelectable()).getUnclippedBoundsInRoot()
        assertTrue("Search at the end of the tabs", search.getUnclippedBoundsInRoot().left >= bar.right)
        searching = true
        search.assertIsSelected()
    }

    @Test
    fun theTabsAreHomeLibraryAndSettingsWithTheChosenOneSelected() {
        show(PlayerUiState())
        composeRule.onNode(hasText("Home") and isSelectable()).assertIsSelected()
        composeRule.onNode(hasText("Library") and isSelectable()).assertIsNotSelected().performClick()
        composeRule.onNode(hasText("Settings") and isSelectable()).assertIsNotSelected().performClick()
        assertEquals(listOf("LIBRARY", "SETTINGS"), pressed)
    }

    @Test
    fun itFollowsTheSong() {
        show(PlayerUiState(song))
        visible("Night Bus Home").assertIsDisplayed()
        visible("Low Signal").assertIsDisplayed()
        player = PlayerUiState(other)
        visible("Hollow").assertIsDisplayed()
        composeRule.onAllNodesWithText("Night Bus Home", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun talkBackHearsTheSongAsOneThingThatCannotBePressedYet() {
        show(PlayerUiState(song))
        composeRule.onNodeWithContentDescription("Night Bus Home, Low Signal, paused").assertHasNoClickAction()
        player = PlayerUiState(song, PlayerActivity.PLAYING)
        composeRule.onNodeWithContentDescription("Night Bus Home, Low Signal, playing").assertIsDisplayed()
        player = PlayerUiState(song.copy(artist = null), PlayerActivity.STOPPED)
        composeRule.onNodeWithContentDescription("Night Bus Home, stopped, press play to retry").assertIsDisplayed()
    }

    @Test
    fun withAPlayerToOpenTheSongOpensIt() {
        opens = true
        show(PlayerUiState(song))
        composeRule.onNodeWithContentDescription("Night Bus Home, Low Signal, paused").assertHasClickAction().performClick()
        assertEquals(listOf("open"), pressed)
    }

    @Test
    fun playAndNextCanBePressed() {
        show(PlayerUiState(song, canSkipNext = true))
        composeRule.onNodeWithContentDescription("Play").assertHeightIsEqualTo(48.dp).assertWidthIsEqualTo(48.dp).performClick()
        composeRule.onNodeWithContentDescription("Next song").assertIsEnabled().performClick()
        player = PlayerUiState(song, PlayerActivity.PLAYING, canSkipNext = true)
        composeRule.onNodeWithContentDescription("Pause").performClick()
        assertEquals(listOf("play", "next", "play"), pressed)
    }

    @Test
    fun nextIsOffOnTheLastSong() {
        show(PlayerUiState(song))
        composeRule.onNodeWithContentDescription("Next song").assertIsNotEnabled()
    }

    @Test
    fun aSongThatTakesLongIsSaidToBeLookedForAndAShortWaitIsNot() {
        composeRule.mainClock.autoAdvance = false
        show(PlayerUiState(song, PlayerActivity.WAITING))
        composeRule.mainClock.advanceTimeBy(350)
        visible("Low Signal").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(150)
        visible("Finding the song…").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Pause").assertIsDisplayed()
    }

    @Test
    fun aStoppedSongSaysHowToGoOn() {
        show(PlayerUiState(song, PlayerActivity.STOPPED))
        visible("Press play to retry").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Play").assertIsDisplayed()
    }

    @Test
    fun withVeryLargeTextItGrowsInsteadOfCuttingTheText() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) { Content(EffectsPolicy()) }
        }
        player = PlayerUiState(song)
        composeRule.waitForIdle()
        val title = visible("Night Bus Home").getUnclippedBoundsInRoot()
        val artist = visible("Low Signal").getUnclippedBoundsInRoot()
        val whole = dock.getUnclippedBoundsInRoot()
        assertTrue("title ${title.top} above dock ${whole.top}", title.top >= whole.top)
        assertTrue("artist $artist over title $title", artist.top >= title.bottom)
        assertTrue("dock is ${whole.height}", whole.height >= SongCapsule + 8.dp + 64.dp)
        TopLevelDestination.entries.forEach { tab ->
            val label = composeRule.onNodeWithText(composeRule.activity.getString(tab.labelRes), useUnmergedTree = true)
            assertTrue("$tab ends below the dock", label.getUnclippedBoundsInRoot().bottom <= whole.bottom)
        }
    }

    @Test
    fun withLessMotionItChangesAtOnce() {
        composeRule.mainClock.autoAdvance = false
        show(PlayerUiState(), EffectsPolicy(lessMotion = true))
        player = PlayerUiState(song)
        repeat(3) { composeRule.mainClock.advanceTimeByFrame() }
        dock.assertHeightIsEqualTo(SongCapsule + 8.dp + 64.dp)
    }

    private fun visible(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true)

    private fun show(first: PlayerUiState, effects: EffectsPolicy = EffectsPolicy()) {
        player = first
        composeRule.setContent { Content(effects) }
    }

    @Composable
    private fun Content(effects: EffectsPolicy) = OpenTuneTheme(darkTheme = true, effects = effects) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            Dock(
                player = player,
                progress = { 0.4f },
                tab = TopLevelDestination.HOME,
                actions = DockActions(
                    onTab = { pressed += it.name },
                    onTogglePlay = { pressed += "play" },
                    onNext = { pressed += "next" },
                    onOpen = if (opens) ({ pressed += "open" }) else null,
                    onSearch = { pressed += "search" },
                ),
                modifier = Modifier.testTag(DOCK),
                searching = searching,
            )
        }
    }

    private companion object {
        const val DOCK = "dock under test"

        /** The song's row (52), the rod (6) and the glass under it (4). */
        val SongCapsule = 62.dp
    }
}
