package com.opentune.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.MainActivity
import com.opentune.app.R
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Where Back goes, in the real app. Steps 4 to 6 add the player, the queue and the search text. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BackOrderTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val state get() = composeRule.activityRule.scenario.state

    @Test
    fun fromHomeBackLeavesTheApp() {
        assertEquals(Lifecycle.State.RESUMED, state)
        Espresso.pressBackUnconditionally()
        assertNotEquals(Lifecycle.State.RESUMED, state)
    }

    @Test
    fun tabsVisitedOnTheWayAreNotVisitedAgain() {
        open(R.string.destination_search)
        open(R.string.destination_library)
        open(R.string.destination_search)
        Espresso.pressBack()
        composeRule.onNode(isScreen(text(R.string.destination_home))).assertIsDisplayed()
        Espresso.pressBackUnconditionally()
        assertNotEquals(Lifecycle.State.RESUMED, state)
    }

    private fun open(tab: Int) {
        composeRule.onNode(isTab(text(tab))).performClick()
        composeRule.onNode(isScreen(text(tab))).assertIsDisplayed()
    }

    private fun text(id: Int) = composeRule.activity.getString(id)
}
