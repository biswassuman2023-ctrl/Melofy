package com.opentune.app.ui

import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.hollow
import com.opentune.app.testing.UiFixtures.nightBus
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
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
    @Inject lateinit var database: OpenTuneDatabase
    @Inject lateinit var favourites: FavouritesRepository
    @Inject lateinit var playlists: UserPlaylistRepository
    @Inject lateinit var history: PlayHistoryRepository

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

    @Test
    fun theLibrarysPagesPassTheChecksInTheDarkTheme() = walkTheLibrary(ThemeChoice.DARK)

    @Test
    fun theLibrarysPagesPassTheChecksInTheLightTheme() = walkTheLibrary(ThemeChoice.LIGHT)

    /**
     * Each page is checked at rest: a row passing behind the dock would be judged by the part of it
     * still to be seen. So the Library and Home are checked at their end, and the Library before
     * anything was played.
     */
    private fun walkTheLibrary(theme: ThemeChoice) {
        val songs = listOf("bus" to "Night Bus Home", "amber" to "Amber", "birch" to "Birch")
            .map { (id, title) -> SongDetails(SongId(id), title, "Artist", duration = 4.minutes) }
        runBlocking {
            appearance.update { it.copy(theme = theme) }
            val list = (playlists.create("Late") as AppResult.Success).value
            songs.forEach {
                database.songIdentityDao().insert(SongIdentityEntity(it.id.value, "test", it.id.value))
                favourites.add(it)
                playlists.add(list, it)
            }
        }
        player.state.value = UiFixtures.nothingQueued()
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Late") and hasClickAction(), TIMEOUT)
        scrollToTheEnd()
        composeRule.enableScreenAccessibilityChecks()
        check()
        listOf(string(R.string.library_favourites), "Late").forEach { page ->
            open(page)
            composeRule.waitUntilExactlyOneExists(hasContentDescription("More for Amber"), TIMEOUT)
            check()
            Espresso.pressBack()
        }

        composeRule.pauseScreenAccessibilityChecks()
        runBlocking { songs.forEach { history.record(it) } }
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.library_recently_played)), TIMEOUT)
        scrollToTheEnd() // the new part starts under the dock
        open(string(R.string.library_recently_played))
        composeRule.waitUntilExactlyOneExists(hasContentDescription(string(R.string.history_clear)), TIMEOUT)
        composeRule.enableScreenAccessibilityChecks()
        check()
        composeRule.pauseScreenAccessibilityChecks()
        composeRule.onNode(isTab(string(R.string.destination_home))).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Amber") and hasClickAction(), TIMEOUT)
        scrollToTheEnd()
        composeRule.enableScreenAccessibilityChecks()
        check()
    }

    private fun scrollToTheEnd() {
        composeRule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.1f) }
        composeRule.waitForIdle()
        // Until the stretch at the end has sprung back, Android takes a touch as holding the list.
        Thread.sleep(STRETCH_MILLIS)
        composeRule.waitForIdle()
    }

    private fun open(title: String) {
        composeRule.waitUntilExactlyOneExists(hasText(title) and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasText(title) and hasClickAction()).performClick()
    }

    private fun walk(theme: ThemeChoice) {
        runBlocking { appearance.update { it.copy(theme = theme) } }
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
        for (part in listOf(R.string.settings_sound, R.string.settings_look, R.string.settings_sources, R.string.files_title, R.string.settings_history, R.string.settings_about)) {
            composeRule.waitUntilExactlyOneExists(hasText(string(part)) and hasClickAction(), TIMEOUT)
            composeRule.onNode(hasText(string(part)) and hasClickAction()).performClick()
            composeRule.waitUntilExactlyOneExists(isScreen(string(part)), TIMEOUT)
            check()
            if (part == R.string.settings_sources) {
                composeRule.waitUntilExactlyOneExists(hasText(string(R.string.server_connect_one)), TIMEOUT)
                composeRule.onNodeWithText(string(R.string.server_connect_one)).performScrollTo().performClick()
                composeRule.waitUntilExactlyOneExists(hasText(string(R.string.server_password)), TIMEOUT)
                check()
                Espresso.pressBack()
            }
            Espresso.pressBack()
        }
    }

    private fun check() {
        composeRule.checkScreenAccessibility()
    }

    private fun string(@StringRes id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private companion object {
        const val TIMEOUT = 5_000L
        const val STRETCH_MILLIS = 1_000L
    }
}
