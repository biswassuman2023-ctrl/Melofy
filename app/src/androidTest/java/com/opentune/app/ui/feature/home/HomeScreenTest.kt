package com.opentune.app.ui.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.testing.FakeSongSaving
import com.opentune.app.testing.SearchFixtures.song
import com.opentune.app.ui.feature.library.SongListActions
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        onStartFrom = { list, from, shuffled -> asked += "${if (shuffled) "shuffle" else "play"} ${from.id.value} of ${list.size}" },
        onPlayNow = { asked += "now ${it.id.value}" },
        onPlayAll = { list -> asked += "all ${list.size}" },
        onSeeAll = { asked += "see all" },
        onFindSong = { asked += "find" },
        onRetry = { asked += "retry" },
        onCardShown = { asked += "shown $it" },
        onLibrary = { asked += "library" },
        onLibraryFiles = { asked += "files" },
        onSources = { asked += "sources" },
        songs = SongListActions({ asked += "next ${it.id.value}" }, { asked += "queue ${it.id.value}" }, FakeSongSaving()),
    )
    private val bus = song("bus", "Night Bus Home", cover = "https://covers/bus.jpg")
    private val hollow = song("hollow", "Hollow")
    private val rose = song("rose", "Rosewater")
    private val featured = listOf(
        FeaturedSong(bus, FeaturedReason.Played(14)),
        FeaturedSong(hollow, FeaturedReason.Played(3)),
        FeaturedSong(rose, FeaturedReason.Favourite),
    )
    private val recent = listOf(song("under", "Undertow"), song("paper", "Paper Moons"))
    private var ui by mutableStateOf(HomeUiState(DayPart.EVENING))

    @Test
    fun theGreetingIsTheHeadingAndHasNoWeekday() {
        show(HomeStage.Empty())
        composeRule.onNode(hasText(text(R.string.home_greeting_evening)) and isHeading()).assertIsDisplayed()
        ui = HomeUiState(DayPart.MORNING, HomeStage.Empty())
        composeRule.onNode(hasText(text(R.string.home_greeting_morning)) and isHeading()).assertIsDisplayed()
    }

    @Test
    fun eachCardSaysWhyItIsThereAndPlaysOrShufflesFromItself() {
        show(HomeStage.Ready(featured, recent))
        composeRule.onNodeWithContentDescription("Song 1 of 3, Night Bus Home, Low Signal, Played 14 times").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Song 1 of 3, Night Bus Home, Low Signal, Played 14 times").performClick()
        assertTrue(asked.contains("play bus of 3"))
        assertEquals("shown https://covers/bus.jpg", asked.first { it.startsWith("shown") })
    }

    @Test
    fun swipingShowsTheNextCardAndTellsWhichCoverIsInView() {
        show(HomeStage.Ready(featured, recent))
        composeRule.onNodeWithContentDescription("Song 1 of 3, Night Bus Home, Low Signal, Played 14 times").performTouchInput { swipeLeft() }
        composeRule.waitUntil(TIMEOUT) { asked.contains("shown null") }
        composeRule.onNodeWithContentDescription("Song 2 of 3, Hollow, Low Signal, Played 3 times").assertIsDisplayed()
    }

    @Test
    fun aCardOffersShuffleAndMoreToTalkBack() {
        show(HomeStage.Ready(featured, recent))
        val card = composeRule.onNodeWithContentDescription("Song 1 of 3, Night Bus Home, Low Signal, Played 14 times")
        val custom = card.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf(text(R.string.home_shuffle), text(R.string.player_more)), custom.map { it.label })
        composeRule.runOnIdle { custom.first().action() }
        composeRule.waitForIdle()
        assertTrue(asked.contains("shuffle bus of 3"))
    }

    @Test
    fun aFavouriteFillingTheCarouselSaysSo() {
        show(HomeStage.Ready(featured, recent))
        composeRule.onNodeWithContentDescription("Song 1 of 3, Night Bus Home, Low Signal, Played 14 times").performTouchInput { swipeLeft() }
        composeRule.onNodeWithContentDescription("Song 2 of 3, Hollow, Low Signal, Played 3 times").assertIsDisplayed()
        // The last card by the pager's own scrolling: a swipe there stretches past the end, and Android's
        // stretch reads its own animation clock, which the test's frame clock never lets end.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        composeRule.onNodeWithContentDescription("Song 3 of 3, Rosewater, Low Signal, ${text(R.string.home_in_favourites)}").assertIsDisplayed()
    }

    @Test
    fun recentlyPlayedPlaysOneOrAllAndLeadsToTheWholeList() {
        show(HomeStage.Ready(emptyList(), recent))
        composeRule.onNode(hasText(text(R.string.library_recently_played)) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Undertow").performClick()
        composeRule.onNodeWithText(text(R.string.home_play_all)).performClick()
        composeRule.onNode(hasClickAction() and hasText(text(R.string.library_recently_played))).performClick()
        assertEquals(listOf("now under", "all 2", "see all"), asked)
    }

    @Test
    fun withOneSongThereAreNoDots() {
        show(HomeStage.Ready(featured.take(1), emptyList()))
        composeRule.onNodeWithContentDescription("Song 1 of 1, Night Bus Home, Low Signal, Played 14 times").assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.home_play_all)).assertCountEquals(0)
    }

    @Test
    fun withNothingPlayedHomeAsksWhatToPlayAndLeadsToSearch() {
        show(HomeStage.Empty())
        composeRule.onNode(hasText(text(R.string.home_empty_title)) and isHeading()).assertIsDisplayed()
        // The reflection under the waterline is decoration: TalkBack hears the question once.
        composeRule.onAllNodesWithText(text(R.string.home_empty_title)).assertCountEquals(1)
        composeRule.onNodeWithText(text(R.string.queue_find_song)).performClick()
        assertEquals(listOf("find"), asked)
    }

    @Test
    fun songsToDiscoverHaveTheirHeadingAndMoreBelowThem() {
        val found = listOf(bus, hollow, rose).map { FeaturedSong(it, FeaturedReason.Discover) }
        show(HomeStage.Ready(found, emptyList(), recent))
        composeRule.onNode(hasText(text(R.string.home_discover_title)) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Song 1 of 3, Night Bus Home, Low Signal, ${text(R.string.home_discover_reason)}").assertIsDisplayed().performClick()
        composeRule.onNode(hasText(text(R.string.home_discover_more)) and isHeading()).performScrollTo().assertIsDisplayed()
        // More to discover leads nowhere of its own: only Recently played has a whole list.
        composeRule.onAllNodes(hasClickAction() and hasText(text(R.string.home_discover_more))).assertCountEquals(0)
        composeRule.onNodeWithText("Undertow").performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.home_play_all)).performScrollTo().performClick()
        assertEquals(listOf("play bus of 3", "now under", "all 2"), asked.filterNot { it.startsWith("shown") })
    }

    @Test
    fun offlineWithNothingSavedSaysSoAndTriesAgain() {
        show(HomeStage.Empty(DiscoveryGap.OFFLINE))
        composeRule.onNodeWithText(text(R.string.home_discover_offline)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.search_try_again)).performClick()
        composeRule.onNodeWithText(text(R.string.queue_find_song)).performClick()
        assertEquals(listOf("retry", "find"), asked)
    }

    @Test
    fun withNoSourceHomeSaysSoOnceAndLeadsToTheSources() {
        composeRule.setContent {
            OpenTuneTheme(darkTheme = true) { HomeContent(ui, actions, PaddingValues()) { Text("the catalogue") } }
        }
        ui = HomeUiState(DayPart.EVENING, HomeStage.Empty(DiscoveryGap.NO_SOURCE))
        composeRule.onNodeWithText(text(R.string.home_discover_no_source)).assertIsDisplayed()
        // The catalogue's sections would only say the same again.
        composeRule.onAllNodesWithText("the catalogue").assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.search_try_again)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.queue_find_song)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.search_open_settings)).performClick()
        assertEquals(listOf("sources"), asked)
        // Any other reason keeps them.
        ui = HomeUiState(DayPart.EVENING, HomeStage.Empty())
        composeRule.onNodeWithText("the catalogue").assertExists()
    }

    @Test
    fun whileLoadingNothingIsClaimed() {
        show(HomeStage.Loading)
        composeRule.onNodeWithContentDescription(text(R.string.home_loading)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.queue_find_song)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.home_empty_title)).assertCountEquals(0)
    }

    @Test
    fun aHistoryThatCantBeReadSaysSoAndTriesAgain() {
        show(HomeStage.Failed)
        composeRule.onNodeWithText(text(R.string.home_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.search_try_again)).performClick()
        assertEquals(listOf("retry"), asked)
    }

    @Test
    fun theRoundButtonOpensYourMelofyWhoseRowsLeadOn() {
        composeRule.setContent {
            OpenTuneTheme(darkTheme = true) { HomeContent(ui, actions, PaddingValues(), kept = YourMelofy(4, 2, 0)) }
        }
        ui = HomeUiState(DayPart.EVENING, HomeStage.Empty())
        composeRule.onNode(hasContentDescription(text(R.string.your_melofy)) and hasClickAction()).performClick()
        composeRule.onNodeWithText("4 favourites, 2 playlists").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.account_not_set_up)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.your_melofy_files)).performClick()
        assertEquals(listOf("files"), asked)
        composeRule.onAllNodesWithText(text(R.string.account_not_set_up)).assertCountEquals(0)
    }

    @Test
    fun withVeryLargeTextEverythingCanStillBeReached() {
        ui = HomeUiState(DayPart.EVENING, HomeStage.Ready(featured, recent))
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                OpenTuneTheme(darkTheme = false) { HomeContent(ui, actions, PaddingValues()) }
            }
        }
        composeRule.onNode(hasContentDescription("Song 1 of 3", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Paper Moons").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.home_play_all)).performScrollTo().assertIsDisplayed()
    }

    private fun show(stage: HomeStage) {
        ui = HomeUiState(DayPart.EVENING, stage)
        composeRule.setContent { OpenTuneTheme(darkTheme = true) { HomeContent(ui, actions, PaddingValues()) } }
    }

    private fun text(id: Int) = composeRule.activity.getString(id)

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
