package com.opentune.app.ui

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.MainActivity
import com.opentune.app.R
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The tabs of the real app, with a player that plays nothing. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class OpenTuneAppNavigationTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun startsOnHomeTab() {
        tab(R.string.destination_home).assertIsSelected()
        tab(R.string.destination_explore).assertIsNotSelected()
        tab(R.string.destination_library).assertIsNotSelected()
        tab(R.string.destination_search).assertIsNotSelected()
        screen(R.string.destination_home).assertIsDisplayed()
    }

    @Test
    fun selectingTabShowsItsScreen() {
        tab(R.string.destination_library).performClick()
        tab(R.string.destination_library).assertIsSelected()
        tab(R.string.destination_home).assertIsNotSelected()
        screen(R.string.destination_library).assertIsDisplayed()

        tab(R.string.destination_explore).performClick()
        tab(R.string.destination_explore).assertIsSelected()
        screen(R.string.destination_explore).assertIsDisplayed()
    }

    @Test
    fun settingsIsTheLastTabAndTheAccountSwitcherLeadsToItToo() {
        composeRule.openSettings(::text)
        screen(R.string.settings_title).assertIsDisplayed()
        tab(R.string.destination_settings).assertIsSelected()
        tab(R.string.destination_home).performClick()
        composeRule.waitUntil(10_000) { composeRule.onAllNodes(isScreen(text(R.string.settings_title))).fetchSemanticsNodes().isEmpty() }
        composeRule.onNode(hasContentDescription(text(R.string.your_melofy))).performClick()
        // Over the whole app: nothing behind it can be reached.
        composeRule.onAllNodes(isTab(text(R.string.destination_home))).assertCountEquals(0)
        composeRule.onNode(hasText(text(R.string.your_melofy_settings)) and hasClickAction()).performClick()
        composeRule.waitUntil(10_000) { composeRule.onAllNodes(isScreen(text(R.string.settings_title))).fetchSemanticsNodes().size == 1 }
        tab(R.string.destination_settings).assertIsSelected()
    }

    @Test
    fun searchIsATabAndIsChosenThere() {
        composeRule.onNode(isSearchTab(text(R.string.destination_search))).performClick()
        screen(R.string.destination_search).assertIsDisplayed()
        // Search opens ready to type, and the dock (its tabs too) makes way for the keyboard
        // until it is put away; on Android 12 the keyboard can be up before the next check runs.
        Espresso.closeSoftKeyboard()
        composeRule.waitUntil(10_000) { composeRule.onAllNodes(isTab(text(R.string.destination_home))).fetchSemanticsNodes().size == 1 }
        composeRule.onNode(isSearchTab(text(R.string.destination_search))).assertIsSelected()
        tab(R.string.destination_home).assertIsNotSelected()
        tab(R.string.destination_library).assertIsNotSelected()
        tab(R.string.destination_explore).assertIsNotSelected()
    }

    @Test
    fun backFromAnotherTabReturnsToHome() {
        tab(R.string.destination_library).performClick()
        tab(R.string.destination_library).assertIsSelected()

        Espresso.pressBack()

        tab(R.string.destination_home).assertIsSelected()
        screen(R.string.destination_home).assertIsDisplayed()
    }

    private fun text(@StringRes id: Int) = composeRule.activity.getString(id)

    private fun tab(@StringRes label: Int) = composeRule.onNode(isTab(text(label)))

    private fun screen(@StringRes title: Int) = composeRule.onNode(isScreen(text(title)))
}
