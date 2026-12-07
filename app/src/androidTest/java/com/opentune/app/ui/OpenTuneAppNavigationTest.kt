package com.opentune.app.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OpenTuneAppNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        composeRule.setContent { OpenTuneTheme { OpenTuneApp() } }
    }

    @Test
    fun startsOnHomeTab() {
        tab(R.string.destination_home).assertIsSelected()
        tab(R.string.destination_search).assertIsNotSelected()
        screenTitle(R.string.destination_home).assertIsDisplayed()
    }

    @Test
    fun selectingTabShowsItsScreen() {
        tab(R.string.destination_search).performClick()

        tab(R.string.destination_search).assertIsSelected()
        tab(R.string.destination_home).assertIsNotSelected()
        screenTitle(R.string.destination_search).assertIsDisplayed()

        tab(R.string.destination_library).performClick()

        tab(R.string.destination_library).assertIsSelected()
        screenTitle(R.string.destination_library).assertIsDisplayed()
    }

    @Test
    fun backFromAnotherTabReturnsToHome() {
        tab(R.string.destination_library).performClick()
        tab(R.string.destination_library).assertIsSelected()

        Espresso.pressBack()

        tab(R.string.destination_home).assertIsSelected()
        screenTitle(R.string.destination_home).assertIsDisplayed()
    }

    private fun text(@StringRes id: Int) = composeRule.activity.getString(id)

    private fun tab(@StringRes labelId: Int) =
        composeRule.onNode(hasText(text(labelId)) and isSelectable())

    private fun screenTitle(@StringRes titleId: Int) =
        composeRule.onNode(hasText(text(titleId)) and !isSelectable())
}
