package com.opentune.app.ui.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.SongId
import com.opentune.app.testing.FakeSongSaving
import com.opentune.app.testing.SearchFixtures
import com.opentune.app.ui.feature.library.SongListActions
import com.opentune.app.ui.theme.OpenTuneTheme
import java.time.DayOfWeek
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Home's screen in each of its states, through the stateless content. */
@RunWith(AndroidJUnit4::class)
class HomeScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val asked = mutableListOf<String>()
    private val actions = HomeActions(
        onSearch = { asked += "search" },
        onSettings = { asked += "settings" },
        onTogglePlay = { asked += "toggle" },
        onOpenQueue = { asked += "queue" },
        onFindSong = { asked += "find" },
        onPlayNow = { asked += "now ${it.id}" },
        songs = SongListActions({ asked += "next ${it.id}" }, { asked += "queue ${it.id}" }, FakeSongSaving()),
    )
    private val greeting = Greeting(DayOfWeek.THURSDAY, DayPart.NIGHT)
    private val bus = song("bus", "Night Bus Home")
    private val nextThree = listOf(song("hollow", "Hollow"), song("under", "Undertow"), song("rose", "Rosewater"))
    private var ui by mutableStateOf(HomeUiState(greeting))

    @Test
    fun aPausedSongSaysWhereItWasLeftAndPlayResumesIt() {
        show(HomeStage.Listening(bus, NowState.Paused(98.seconds), HomeNext.InOrder(nextThree, 2)))
        composeRule.onNode(hasText("Thursday night") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Left at 1:38").assertIsDisplayed()
        composeRule.onNodeWithText("Night Bus Home").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.player_play)).performClick()
        assertEquals(listOf("toggle"), asked)
    }

    @Test
    fun aSongThatHasNotStartedIsReadyAndAPlayingOneShowsPause() {
        show(HomeStage.Listening(bus, NowState.Paused(Duration.ZERO), null))
        composeRule.onNodeWithText(text(R.string.home_ready)).assertIsDisplayed()
        ui = HomeUiState(greeting, HomeStage.Listening(bus, NowState.Playing, null))
        composeRule.onNodeWithText(text(R.string.home_playing)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.player_pause)).assertIsDisplayed()
        ui = HomeUiState(greeting, HomeStage.Listening(bus, NowState.Stopped, null))
        composeRule.onNodeWithText(text(R.string.player_press_play_to_retry)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.player_play)).assertIsDisplayed()
    }

    @Test
    fun upNextNamesTheNextSongAndOpensTheQueue() {
        show(HomeStage.Listening(bus, NowState.Playing, HomeNext.InOrder(nextThree, 2)))
        composeRule.onNode(hasText(text(R.string.queue_up_next)) and isHeading()).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Hollow, then 2 more") and hasClickAction()).performScrollTo().performClick()
        assertEquals(listOf("queue"), asked)
    }

    @Test
    fun whileShuffledHomeClaimsNoOrder() {
        show(HomeStage.Listening(bus, NowState.Playing, HomeNext.Shuffled(nextThree, 6)))
        composeRule.onNodeWithText(text(R.string.home_in_queue)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("6 songs, shuffled").assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.queue_up_next)).assertCountEquals(0)
    }

    @Test
    fun recentlyPlayedIsThereOnlyWhenSomethingWasPlayed() {
        show(HomeStage.Listening(bus, NowState.Playing, HomeNext.InOrder(nextThree, 2)))
        composeRule.onAllNodesWithText(text(R.string.library_recently_played)).assertCountEquals(0)
        ui = ui.copy(recent = listOf(SearchFixtures.hollow, SearchFixtures.glasshouse))
        composeRule.onNode(hasText(text(R.string.library_recently_played)) and isHeading()).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Glasshouse") and hasClickAction()).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("More for Glasshouse").performClick()
        composeRule.onNodeWithText(text(R.string.song_menu_play_next)).performClick()
        composeRule.onNodeWithContentDescription("More for Glasshouse").performClick()
        composeRule.onNodeWithText(text(R.string.song_menu_add_to_queue)).performClick()
        assertEquals(listOf("now glass", "next glass", "queue glass"), asked)
    }

    @Test
    fun theLastSongHasNoUpNext() {
        show(HomeStage.Listening(bus, NowState.Playing, null))
        composeRule.onAllNodesWithText(text(R.string.queue_up_next)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.home_in_queue)).assertCountEquals(0)
    }

    @Test
    fun searchAndSettingsAreAtTheTop() {
        show(HomeStage.Listening(bus, NowState.Playing, null))
        composeRule.onNodeWithText(text(R.string.search_field_hint)).performClick()
        composeRule.onNodeWithContentDescription(text(R.string.home_settings)).performClick()
        assertEquals(listOf("search", "settings"), asked)
    }

    @Test
    fun withNothingQueuedHomeAsksWhatToPlayAndLeadsToSearch() {
        show(HomeStage.Empty)
        composeRule.onNode(hasText(text(R.string.home_empty_title)) and isHeading()).assertIsDisplayed()
        // The reflection under the waterline is decoration: TalkBack hears the question once.
        composeRule.onAllNodesWithText(text(R.string.home_empty_title)).assertCountEquals(1)
        composeRule.onNodeWithText(text(R.string.queue_find_song)).performClick()
        composeRule.onNodeWithText(text(R.string.search_field_hint)).assertIsDisplayed()
        assertEquals(listOf("find"), asked)
    }

    @Test
    fun whileLoadingNothingIsClaimed() {
        show(HomeStage.Loading)
        composeRule.onNodeWithContentDescription(text(R.string.home_loading)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.queue_find_song)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.home_empty_title)).assertCountEquals(0)
    }

    @Test
    fun withVeryLargeTextEverythingCanStillBeReached() {
        ui = HomeUiState(greeting, HomeStage.Listening(bus, NowState.Paused(98.seconds), HomeNext.InOrder(nextThree, 2)))
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                OpenTuneTheme(darkTheme = false) { HomeContent(ui, actions, PaddingValues()) }
            }
        }
        composeRule.onNodeWithText("Night Bus Home").performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Hollow, then 2 more") and hasClickAction()).performScrollTo().assertIsDisplayed()
    }

    private fun show(stage: HomeStage) {
        ui = HomeUiState(greeting, stage)
        composeRule.setContent { OpenTuneTheme(darkTheme = true) { HomeContent(ui, actions, PaddingValues()) } }
    }

    private fun song(id: String, title: String) = HomeSong(SongId(id), title, "Low Signal", null)

    private fun text(id: Int) = composeRule.activity.getString(id)

    private fun hasText(value: String) = androidx.compose.ui.test.hasText(value)
}
