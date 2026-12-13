package com.opentune.app.ui

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
        tab(R.string.destination_search).assertIsNotSelected()
        screen(R.string.destination_home).assertIsDisplayed()
    }

    @Test
    fun selectingTabShowsItsScreen() {
        tab(R.string.destination_search).performClick()

        tab(R.string.destination_search).assertIsSelected()
        tab(R.string.destination_home).assertIsNotSelected()
        screen(R.string.destination_search).assertIsDisplayed()

        tab(R.string.destination_library).performClick()

        tab(R.string.destination_library).assertIsSelected()
        screen(R.string.destination_library).assertIsDisplayed()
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
