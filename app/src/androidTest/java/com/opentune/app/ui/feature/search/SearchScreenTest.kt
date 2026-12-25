package com.opentune.app.ui.feature.search

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.testing.SearchFixtures.glasshouse
import com.opentune.app.testing.SearchFixtures.hollow
import com.opentune.app.testing.SearchFixtures.nightBus
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Search's screen in each of its states, with a view model that only remembers what it was asked. */
@RunWith(AndroidJUnit4::class)
class SearchScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var ui by mutableStateOf(SearchUiState())
    private val field = TextFieldState()
    private val asked = mutableListOf<String>()
    private val actions = SearchActions(
        onSearch = { asked += "search $it" },
        onRetry = { asked += "retry" },
        onClear = { asked += "clear" },
        onPlay = { asked += "play ${it.id}" },
        onPlayNext = { asked += "playNext ${it.id}" },
        onAddToQueue = { asked += "addToQueue ${it.id}" },
        onRemoveRecent = { asked += "remove $it" },
        onClearRecent = { asked += "clearRecent" },
        onOpenSettings = { asked += "openSettings" },
        onForget = { asked += "forget ${it.id}" },
    )

    @Test
    fun theFirstVisitSaysWhatSearchIsFor() {
        show(SearchStage.Resting(emptyList()))
        text(R.string.search_first_visit).assertIsDisplayed()
    }

    @Test
    fun theSongsFoundBeforePlayAndCanBeTakenOut() {
        show(SearchStage.Resting(listOf("hollow"), listOf(hollow, nightBus)))
        text(R.string.search_found_before).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Hollow", substring = true) and hasClickAction() and !hasContentDescription(string(R.string.search_remove_recent, "hollow")))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNode(hasContentDescription("Hollow", substring = true) and hasClickAction() and !hasContentDescription(string(R.string.search_remove_recent, "hollow")))
            .performTouchInput { longClick() }
        text(R.string.search_forget_song).performScrollTo().performClick()
        assertEquals(listOf("play hollow", "forget hollow"), asked)
    }

    @Test
    fun aKindOfMusicIsSearchedForWhenPressed() {
        show(SearchStage.Resting(emptyList()))
        val words = composeRule.activity.resources.getStringArray(R.array.search_starter_words).first()
        composeRule.onNodeWithText(words).performScrollTo().performClick()
        assertEquals(listOf("search $words"), asked)
    }

    @Test
    fun aRecentSearchCanBeSearchedAgainOrRemoved() {
        show(SearchStage.Resting(listOf("hollow", "night bus")))
        composeRule.onNodeWithText("night bus").performClick()
        composeRule.onNodeWithContentDescription(string(R.string.search_remove_recent, "hollow")).performClick()
        assertEquals(listOf("search night bus", "remove hollow"), asked)
        assertEquals("night bus", field.text.toString())
    }

    @Test
    fun clearingRecentSearchesAsksFirst() {
        show(SearchStage.Resting(listOf("hollow", "night bus")))
        text(R.string.search_clear_recent).performClick()
        text(R.string.search_clear_recent_question).assertIsDisplayed()
        text(R.string.search_cancel).performClick()
        assertTrue(asked.isEmpty())

        text(R.string.search_clear_recent).performClick()
        text(R.string.search_clear_recent_confirm).performClick()
        assertEquals(listOf("clearRecent"), asked)
    }

    @Test
    fun theKeyboardsSearchKeySearchesTheWordsTyped() {
        show(SearchStage.Resting(emptyList()))
        searchField().performTextInput("night bus")
        searchField().performImeAction()
        assertEquals(listOf("search night bus"), asked)
        searchField().assertIsNotFocused()
    }

    @Test
    fun aSuggestionIsSearchedWhenChosen() {
        field.edit { replace(0, length, "nig") }
        show(SearchStage.Typing(listOf("night bus home", "nightfall")), query = "nig")
        composeRule.onNode(hasText("night bus home")).performClick()
        assertEquals(listOf("search night bus home"), asked)
        assertEquals("night bus home", field.text.toString())
    }

    @Test
    fun aSongFoundPlaysWhenPressedAndItsMenuOffersTheQueue() {
        show(SearchStage.Results(listOf(nightBus, hollow, glasshouse), missing = false))
        composeRule.onNodeWithText("Hollow").performClick()
        more(nightBus).performClick()
        text(R.string.song_menu_play_next).performClick()
        composeRule.waitForIdle()
        more(glasshouse).performClick()
        text(R.string.song_menu_add_to_queue).performClick()
        composeRule.waitForIdle()
        more(hollow).performClick()
        text(R.string.song_menu_play_now).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("play hollow", "playNext bus", "addToQueue glass", "play hollow"), asked)
    }

    @Test
    fun theFirstSongStandsOutAndTalkBackHearsHowManyWereFound() {
        show(SearchStage.Results(listOf(nightBus, hollow, glasshouse), missing = false))
        composeRule.onNode(hasContentDescription(composeRule.activity.resources.getQuantityString(R.plurals.search_found, 3, 3))).assertExists()
        composeRule.onNodeWithText("Night Bus Home").performClick()
        assertEquals(listOf("play bus"), asked)
    }

    @Test
    fun songsMissingFromAFailedSourceCanBeAskedForAgain() {
        show(SearchStage.Results(listOf(nightBus, hollow), missing = true))
        text(R.string.search_some_missing).assertIsDisplayed()
        text(R.string.search_try_again).performClick()
        assertEquals(listOf("retry"), asked)
    }

    @Test
    fun searchingIsShownAndAnnounced() {
        show(SearchStage.Loading)
        composeRule.onNode(hasContentDescription(string(R.string.search_loading))).assertExists()
    }

    @Test
    fun noMatchClearsTheFieldForAnotherTry() {
        field.edit { replace(0, length, "zzzz") }
        show(SearchStage.NoMatch, query = "zzzz")
        text(R.string.search_no_match_detail).assertIsDisplayed()
        text(R.string.search_no_match_action).performClick()
        assertEquals(listOf("clear"), asked)
        assertEquals("", field.text.toString())
        searchField().assertIsFocused()
    }

    @Test
    fun noConnectionOffersTryAgain() {
        show(SearchStage.Failed(FailReason.NETWORK, listOf("Test Music")))
        text(R.string.search_offline_title).assertIsDisplayed()
        text(R.string.search_try_again).performClick()
        assertEquals(listOf("retry"), asked)
    }

    @Test
    fun aFailingSourceIsNamed() {
        show(SearchStage.Failed(FailReason.SOURCE, listOf("Test Music")))
        text(R.string.search_source_error_title).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.search_source_error_detail, "Test Music")).assertIsDisplayed()
        text(R.string.search_try_again).performClick()
        assertEquals(listOf("retry"), asked)
    }

    @Test
    fun withNoSourceOpenSettingsIsTheOnlyWayOn() {
        show(SearchStage.SourcesOff)
        text(R.string.search_off_detail).assertIsDisplayed()
        composeRule.onAllNodesWithText(string(R.string.search_try_again)).assertCountEquals(0)
        // Since step 7 Settings exists, so the turned-off source leads there (and never searches again).
        text(R.string.search_open_settings).performClick()
        assertEquals(listOf("openSettings"), asked)
    }

    @Test
    fun theCrossEmptiesTheFieldAndKeepsTheKeyboard() {
        show(SearchStage.Resting(emptyList()))
        searchField().performTextInput("night")
        composeRule.onNodeWithContentDescription(string(R.string.search_clear_text)).performClick()
        assertEquals("", field.text.toString())
        assertEquals(listOf("clear"), asked)
        searchField().assertIsFocused()
    }

    @Test
    fun theArrowAndBackReturnToTheRecentSearches() {
        field.edit { replace(0, length, "night") }
        show(SearchStage.Results(listOf(nightBus), missing = false), query = "night")
        composeRule.onNodeWithContentDescription(string(R.string.search_back)).performClick()
        assertEquals("", field.text.toString())

        searchField().performTextInput("hollow")
        // The first Back may only close the keyboard, if the test opened one.
        Espresso.pressBack()
        composeRule.waitForIdle()
        if (field.text.isNotEmpty()) Espresso.pressBack()
        composeRule.waitForIdle()
        assertEquals("", field.text.toString())
        assertEquals(listOf("clear", "clear"), asked)
        searchField().assertIsNotFocused()
    }

    private fun show(stage: SearchStage, query: String = "") {
        ui = SearchUiState(query, stage)
        composeRule.setContent {
            OpenTuneTheme { SearchContent(ui, field, actions, PaddingValues()) }
        }
    }

    private fun searchField() = composeRule.onNode(hasSetTextAction())

    private fun more(song: Song) = composeRule.onNodeWithContentDescription(string(R.string.search_more_for, song.title))

    private fun text(@StringRes id: Int) = composeRule.onNodeWithText(string(id))

    private fun string(@StringRes id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)
}
