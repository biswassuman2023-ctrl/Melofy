package com.opentune.app.ui

import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.domain.model.AccountState
import com.opentune.app.testing.FakeAccounts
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

    @Inject lateinit var accounts: FakeAccounts
    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository
    @Inject lateinit var database: OpenTuneDatabase
    @Inject lateinit var favourites: FavouritesRepository
    @Inject lateinit var playlists: UserPlaylistRepository
    @Inject lateinit var history: PlayHistoryRepository
    @Inject lateinit var browse: com.opentune.app.testing.FakeBrowse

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

    @Test
    fun exploreAndThePagesItOpensPassTheChecksInTheDarkTheme() = walkExplore(ThemeChoice.DARK)

    @Test
    fun exploreAndThePagesItOpensPassTheChecksInTheLightTheme() = walkExplore(ThemeChoice.LIGHT)

    /** Explore at its top and at its end, then a mood's page and an album's page (made-up items). */
    private fun walkExplore(theme: ThemeChoice) {
        runBlocking { appearance.update { it.copy(theme = theme) } }
        browse.showEverything()
        player.state.value = UiFixtures.nothingQueued()
        composeRule.onNode(isTab(string(R.string.destination_explore))).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_explore)), TIMEOUT)
        composeRule.enableScreenAccessibilityChecks()
        check()
        open("Chill")
        composeRule.waitUntilExactlyOneExists(hasText("Quiet Hours") and hasClickAction(), TIMEOUT)
        check()
        Espresso.pressBack()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_explore)), TIMEOUT)
        composeRule.pauseScreenAccessibilityChecks()
        composeRule.onNode(hasText("Tide Tables") and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Harbour") and hasClickAction(), TIMEOUT)
        composeRule.enableScreenAccessibilityChecks()
        check()
    }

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
        // The three favourites fill Home's carousel, so nothing is left for its Recently played.
        composeRule.waitUntilExactlyOneExists(hasContentDescription("Song 1 of 3", substring = true), TIMEOUT)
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
        runBlocking {
            appearance.update { it.copy(theme = theme) }
            // Home's carousel (played twice) and its Recently played (once).
            listOf("amber" to "Amber", "birch" to "Birch", "cedar" to "Cedar").forEachIndexed { index, (id, title) ->
                database.songIdentityDao().insert(SongIdentityEntity(id, "test", id))
                repeat(if (index == 0) 2 else 1) { history.record(SongDetails(SongId(id), title, "Artist", duration = 4.minutes)) }
            }
        }
        player.state.value = UiFixtures.paused(nightBus, hollow)
        composeRule.waitUntilExactlyOneExists(hasContentDescription("Song 1 of 1", substring = true), TIMEOUT)
        // At rest Recently played's last row passes behind the dock and would be judged by the sliver
        // still showing, so Home is checked at its end, where every row lies clear of the dock.
        scrollToTheEnd()
        composeRule.enableScreenAccessibilityChecks()
        check()

        composeRule.onNode(isSearchTab(string(R.string.destination_search))).performClick()
        check()
        // Search opens ready to type, and the dock makes way for the keyboard.
        Espresso.closeSoftKeyboard()
        composeRule.waitUntilExactlyOneExists(isTab(string(R.string.destination_library)), TIMEOUT)
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        check()

        // The player, opened from the dock, then the queue over it.
        composeRule.onNode(hasContentDescription(nightBus.title, substring = true) and hasClickAction()).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.player_pane)), TIMEOUT)
        check()
        composeRule.onNode(hasContentDescription(string(R.string.queue_pane)) and hasClickAction()).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.queue_pane)), TIMEOUT)
        check()
        Espresso.pressBack()
        Espresso.pressBack()

        composeRule.onNode(isTab(string(R.string.destination_home))).performClick()
        accounts.state.value = AccountState.SignedOut()
        composeRule.openSettings(::string)
        composeRule.pauseScreenAccessibilityChecks()
        scrollToTheEnd() // as above: at its top a row passes behind the dock on a tall phone
        composeRule.enableScreenAccessibilityChecks()
        check()
        for (part in listOf(R.string.account_heading, R.string.settings_sound, R.string.settings_look, R.string.settings_sources, R.string.files_title, R.string.settings_history, R.string.settings_about)) {
            composeRule.waitUntilExactlyOneExists(hasText(string(part)) and hasClickAction(), TIMEOUT)
            composeRule.onNode(hasText(string(part)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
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
