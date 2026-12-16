package com.opentune.app.ui

import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.hollow
import com.opentune.app.testing.UiFixtures.nightBus
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android's Accessibility Test Framework over every main screen of the real app, in both themes:
 * touch targets of 48, text contrast, things to say for TalkBack, duplicate or clashing labels.
 * Any check it fails fails the test (how they run on each Android version: ScreenAccessibilityChecks.kt).
 * It is not TalkBack itself: no one listened to the spoken order.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AccessibilityChecksTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun everyScreenPassesTheChecksInTheDarkTheme() = walk(ThemeChoice.DARK)

    @Test
    fun everyScreenPassesTheChecksInTheLightTheme() = walk(ThemeChoice.LIGHT)

    @Test
    fun withNothingQueuedHomeAndLibraryPassTheChecks() {
        player.state.value = UiFixtures.nothingQueued()
        composeRule.enableScreenAccessibilityChecks()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_home)), TIMEOUT)
        check()
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        check()
    }

    private fun walk(theme: ThemeChoice) {
        runBlocking { appearance.setTheme(theme) }
        player.state.value = UiFixtures.paused(nightBus, hollow)
        composeRule.enableScreenAccessibilityChecks()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_home)), TIMEOUT)
        check()

        composeRule.onNode(isTab(string(R.string.destination_search))).performClick()
        check()
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        check()

        // The player, opened from the dock, then the queue over it.
        composeRule.onNode(hasContentDescription(nightBus.title, substring = true) and hasClickAction()).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.player_pane)), TIMEOUT)
        check()
        composeRule.onNode(hasContentDescription(string(R.string.up_next_song, hollow.title)) and hasClickAction()).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.queue_pane)), TIMEOUT)
        check()
        Espresso.pressBack()
        Espresso.pressBack()

        composeRule.onNode(isTab(string(R.string.destination_home))).performClick()
        composeRule.onNode(hasContentDescription(string(R.string.home_settings)) and hasClickAction()).performClick()
        check()
    }

    private fun check() {
        composeRule.checkScreenAccessibility()
    }

    private fun string(@StringRes id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
