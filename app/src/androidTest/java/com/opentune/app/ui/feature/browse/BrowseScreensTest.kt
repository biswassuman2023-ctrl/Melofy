package com.opentune.app.ui.feature.browse

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.repository.Browsed
import com.opentune.app.testing.BrowseFixtures
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Explore, a mood's page and an album's page, through their stateless content, on made-up items. */
@RunWith(AndroidJUnit4::class)
class BrowseScreensTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val asked = mutableListOf<String>()
    private val links = BrowseLinks(
        onMood = { asked += "mood ${it.title}" },
        onCollection = { asked += "open ${it.title}" },
        onPlayVideo = { asked += "video ${it.title}" },
        onVideoMore = { asked += "video menu ${it.title}" },
        onExplore = { asked += "explore" },
        onRetry = { asked += "retry" },
    )
    private var feed by mutableStateOf<Browsed<com.opentune.app.domain.model.BrowseFeed>>(Browsed.Ready(BrowseFixtures.feed))
    private var moods by mutableStateOf<Browsed<List<com.opentune.app.domain.model.MoodCategory>>>(Browsed.Ready(BrowseFixtures.moods))

    @Test
    fun exploreShowsMoodsAlbumsVideosGenresAndMixesThatEachLeadSomewhere() {
        explore()
        composeRule.onNode(hasText(text(R.string.explore_title)) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Chill").performClick()
        scrollTo(hasText("Tide Tables"))
        composeRule.onNodeWithText("Tide Tables").performClick()
        // A single says what it is, and whose.
        composeRule.onNodeWithText(text(R.string.browse_single_by, "Idris"), useUnmergedTree = true).assertExists()
        scrollTo(hasText("Jazz"))
        composeRule.onNodeWithText("Jazz").performClick()
        scrollTo(hasText("Evening mixes"))
        composeRule.onNode(hasText("Evening mixes") and isHeading()).assertExists()
        // At the page's very end a touch can land past the screen; the link is what is checked here.
        composeRule.onNodeWithText("Quiet Hours").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("mood Chill", "open Tide Tables", "mood Jazz", "open Quiet Hours"), asked)
    }

    @Test
    fun aMusicVideoIsLabelledAndPlaysItsSoundWhenPressedAndHoldingOpensItsMenu() {
        explore()
        val video = hasContentDescription(text(R.string.browse_video_spoken, BrowseFixtures.video.title, "Low Signal"))
        scrollTo(video)
        composeRule.onNode(video).performClick()
        composeRule.onNode(video).performTouchInput { longClick() }
        assertEquals(listOf("video ${BrowseFixtures.video.title}", "video menu ${BrowseFixtures.video.title}"), asked)
    }

    @Test
    fun theSearchEntryOpensSearch() {
        explore()
        composeRule.onNode(hasText(text(R.string.explore_search)) and hasClickAction()).performClick()
        assertEquals(listOf("search"), asked)
    }

    @Test
    fun offlineExploreSaysSoOnceAndOffersTryAgain() {
        feed = Browsed.Missing(DiscoveryGap.OFFLINE)
        moods = Browsed.Missing(DiscoveryGap.OFFLINE)
        explore()
        composeRule.onNodeWithText(text(R.string.browse_offline)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.browse_offline)).assertCountEquals(1)
        composeRule.onNodeWithText(text(R.string.search_try_again)).performClick()
        assertEquals(listOf("retry"), asked)
    }

    @Test
    fun withNoSourceThereIsNoTryAgainButNothingIsPretended() {
        feed = Browsed.Missing(DiscoveryGap.NO_SOURCE)
        moods = Browsed.Missing(DiscoveryGap.NO_SOURCE)
        explore()
        composeRule.onNodeWithText(text(R.string.browse_no_source)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.search_try_again)).assertCountEquals(0)
        composeRule.onAllNodesWithText("Chill").assertCountEquals(0)
    }

    @Test
    fun whileLoadingTheSectionsSayLoading() {
        feed = Browsed.Loading
        moods = Browsed.Loading
        explore()
        assertTrue(composeRule.onAllNodes(hasContentDescription(text(R.string.browse_loading))).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun homesPartFromTheCatalogueLeadsToExploreAndShowsOnlyTheMoods() {
        composeRule.setContent { OpenTuneTheme { androidx.compose.foundation.layout.Column { HomeBrowse(feed, moods, links) } } }
        composeRule.onNodeWithText("Chill").assertIsDisplayed()
        // Genres are Explore's; Home's shelf is the moods.
        composeRule.onAllNodesWithText("Jazz").assertCountEquals(0)
        composeRule.onNode(hasText(text(R.string.browse_moods)) and isHeading()).performClick()
        assertEquals(listOf("explore"), asked)
    }

    @Test
    fun anAlbumsPagePlaysItsSongsFromThePressedOneOrAllOrShuffled() {
        val played = mutableListOf<String>()
        val play = CollectionPlay(onPlay = { songs, song, shuffled -> played += "${songs.size} ${song?.title} $shuffled" }, songs = null)
        composeRule.setContent {
            OpenTuneTheme { CollectionContent("Tide Tables", PageState.Ready(BrowseFixtures.albumPage), play, { played += "back" }, {}, PaddingValues(top = 24.dp)) }
        }
        composeRule.onNodeWithText("3 songs • 11 minutes").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.library_play)).performClick()
        composeRule.onNodeWithText(text(R.string.library_shuffle)).performClick()
        composeRule.onNodeWithText("Undertow").performClick()
        assertEquals(listOf("3 null false", "3 null true", "3 Undertow false"), played)
    }

    @Test
    fun aPageThatIsGoneSaysSoAndLeadsBack() {
        var back = 0
        composeRule.setContent {
            OpenTuneTheme {
                CollectionContent("Tide Tables", PageState.Failed(offline = false, gone = true), CollectionPlay({ _, _, _ -> }, null), { back++ }, {}, PaddingValues())
            }
        }
        composeRule.onNodeWithText(text(R.string.browse_gone_title)).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.settings_back)) and hasClickAction()).performClick()
        assertEquals(1, back)
    }

    @Test
    fun aMoodsPageShowsItsShelvesUnderTheirNames() {
        val shelves = listOf(com.opentune.app.domain.model.BrowseShelf("Slow mornings", BrowseFixtures.mixes))
        composeRule.setContent { OpenTuneTheme { MoodContent("Chill", PageState.Ready(shelves), links, {}, {}, PaddingValues()) } }
        composeRule.onNode(hasText("Slow mornings") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Long Road").performClick()
        assertEquals(listOf("open Long Road"), asked)
    }

    private fun explore() = composeRule.setContent {
        OpenTuneTheme { ExploreContent(feed, moods, links, onSearch = { asked += "search" }, padding = PaddingValues(top = 24.dp, bottom = 24.dp)) }
    }

    /** To the middle of the page: a shelf scrolls sideways itself, so scrolling only that wouldn't show it. */
    private fun scrollTo(matcher: SemanticsMatcher) {
        val page = composeRule.onAllNodes(hasScrollAction() and SemanticsMatcher.keyNotDefined(SemanticsProperties.HorizontalScrollAxisRange)).onFirst()
        page.performScrollToNode(matcher)
        val target = composeRule.onAllNodes(matcher).onFirst().fetchSemanticsNode()
        val away = target.positionInRoot.y + target.size.height / 2f - page.fetchSemanticsNode().size.height / 2f
        page.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, away) }
        composeRule.waitForIdle()
    }

    private fun text(@StringRes id: Int, vararg args: Any) = composeRule.activity.getString(id, *args)
}
