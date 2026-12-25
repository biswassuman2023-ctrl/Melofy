package com.opentune.app.ui.feature.home

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.view.WindowCompat
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.domain.model.Discovery
import com.opentune.app.testing.FakeDiscovery
import com.opentune.app.testing.SearchFixtures.song
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.isSearchTab
import com.opentune.app.ui.isTab
import com.opentune.app.ui.openSettings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Home, Library and Settings in the real app: the real view models, appearance file and provider
 * registries, a scripted search source that never touches the network, and a player that plays nothing.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HomeInAppTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var playback: PlaybackSettingsRepository

    @Inject lateinit var appearance: AppearanceRepository

    @Inject lateinit var database: OpenTuneDatabase

    @Inject lateinit var history: PlayHistoryRepository

    @Inject lateinit var discovery: FakeDiscovery

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun withNoSourceHomeSaysSoOnceAndOpensTheMusicSources() {
        player.state.value = UiFixtures.nothingQueued()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.home_empty_title)), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.home_discover_no_source)).assertExists()
        composeRule.onAllNodesWithText(string(R.string.browse_no_source)).assertCountEquals(0)
        composeRule.onNodeWithText(string(R.string.search_open_settings)).performClick()
        composeRule.onNode(isScreen(string(R.string.settings_sources))).assertIsDisplayed()
    }

    @Test
    fun theSearchTabOpensSearchAndPressedAgainIsReadyToType() {
        player.state.value = UiFixtures.paused()
        composeRule.onNode(isSearchTab(string(R.string.destination_search))).performClick()
        composeRule.onNode(isScreen(string(R.string.destination_search))).assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onNode(isSearchTab(string(R.string.destination_search))).performClick()
        composeRule.waitUntilExactlyOneExists(hasSetTextAction() and isFocused(), TIMEOUT)
    }

    @Test
    fun theMostPlayedSongIsACardThatPlaysTheCarouselFromItself() {
        listOf("bus" to "Night Bus Home", "hollow" to "Hollow").forEach { (id, title) ->
            runBlocking { database.songIdentityDao().insert(SongIdentityEntity(id, "test", "ref-$id")) }
            repeat(if (id == "bus") 3 else 2) { runBlocking { history.record(SongDetails(SongId(id), title, "Low Signal")) } }
        }
        player.state.value = UiFixtures.nothingQueued()
        val card = hasContentDescription("Song 1 of 2, Night Bus Home, Low Signal, Played 3 times")
        composeRule.waitUntilExactlyOneExists(card, TIMEOUT)
        composeRule.onNode(card).performClick()
        composeRule.waitUntil(TIMEOUT) { player.commands.any { it.startsWith("play [bus, hollow] from 0") } }
    }

    @Test
    fun aNewListenerSeesSongsToDiscoverAndPlaysThemFromACard() {
        discovery.state.value = Discovery.Found((1..9).map { song("d$it", "Found $it", "Artist $it", cover = "https://covers/d$it") })
        player.state.value = UiFixtures.nothingQueued()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.home_discover_title)), TIMEOUT)
        val card = hasContentDescription("Song 1 of 3, Found 1, Artist 1, ${string(R.string.home_discover_reason)}")
        composeRule.onNode(card).performClick()
        composeRule.waitUntil(TIMEOUT) { player.commands.any { it.startsWith("play [d1, d2, d3] from 0") } }
        composeRule.onNode(hasText(string(R.string.home_discover_more))).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun recentlyPlayedLeadsToTheWholeListInTheLibrary() {
        runBlocking { database.songIdentityDao().insert(SongIdentityEntity("amber", "test", "ref-amber")) }
        runBlocking { history.record(SongDetails(SongId("amber"), "Amber", "Low Signal")) }
        player.state.value = UiFixtures.nothingQueued()
        val heading = hasText(string(R.string.library_recently_played)) and hasClickAction()
        composeRule.waitUntilExactlyOneExists(heading, TIMEOUT)
        composeRule.onNode(heading).performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.library_recently_played)), TIMEOUT)
        composeRule.onNode(isTab(string(R.string.destination_library))).assertIsSelected()
        Espresso.pressBack()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_library)), TIMEOUT)
    }

    @Test
    fun theStatusBarIconsFollowTheThemeOnHome() {
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.LIGHT) } }
        player.state.value = UiFixtures.paused()
        composeRule.waitUntil(TIMEOUT) { darkIcons() }
        // Home has no cover across its top any more, so nothing turns them white, even after a while.
        Thread.sleep(1_500)
        composeRule.waitForIdle()
        assertEquals(true, darkIcons())
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.DARK) } }
        composeRule.waitUntil(TIMEOUT) { !darkIcons() }
    }

    @Test
    fun settingsIsATabWhosePagesHaveNoDockAndBackReturnsHome() {
        player.state.value = UiFixtures.paused()
        openSettings()
        composeRule.onNode(isTab(string(R.string.destination_settings))).assertIsSelected()
        composeRule.onNode(hasContentDescription(string(R.string.settings_back))).assertDoesNotExist()
        openPart(R.string.settings_look)
        // Its pages have no dock, and a way back.
        composeRule.waitUntil(TIMEOUT) { composeRule.onAllNodes(isTab(string(R.string.destination_library))).fetchSemanticsNodes().isEmpty() }
        composeRule.onNode(hasContentDescription(string(R.string.settings_back))).assertIsDisplayed()
        Espresso.pressBack()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.settings_title)), TIMEOUT)
        Espresso.pressBack()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_home)), TIMEOUT)
        composeRule.onNode(isTab(string(R.string.destination_home))).assertIsSelected()
    }

    @Test
    fun aThemeChosenInSettingsTakesEffectWithoutRestartingTheApp() {
        player.state.value = UiFixtures.paused()
        openSettings()
        openPart(R.string.settings_look)
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.settings_theme_light)) and hasClickAction(), TIMEOUT)
        val before = composeRule.activity
        composeRule.onNode(hasText(string(R.string.settings_theme_light)) and hasClickAction()).performClick()
        composeRule.waitUntil(TIMEOUT) { runBlocking { appearance.appearance.first().theme } == ThemeChoice.LIGHT }
        composeRule.waitForIdle()
        assertSame(before, composeRule.activity)
        composeRule.onNode(isScreen(string(R.string.settings_look))).assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.settings_theme_light)) and selected()).assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.settings_less_motion)) and hasClickAction()).performClick()
        composeRule.waitUntil(TIMEOUT) { runBlocking { appearance.appearance.first().lessMotion } }
    }

    @Test
    fun turningSearchOffLeavesSearchSayingSoAndOpenSettingsLeadsBack() {
        player.state.value = UiFixtures.paused()
        openSettings()
        openPart(R.string.settings_sources)
        val searchSwitch = composeRule.onNode(hasText(string(R.string.settings_use_for_search)) and hasClickAction())
        // The sources section appears once their settings have been read from disk, off the main thread.
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.settings_use_for_search)) and hasClickAction(), TIMEOUT)
        searchSwitch.performScrollTo().performClick()
        // The switch shows what is saved, and the save reaches the disk off the main thread, which Compose's
        // idle wait doesn't cover; checking at once raced it (once on Android 16, once on Android 12).
        composeRule.waitUntil(TIMEOUT) { runCatching { searchSwitch.assertIsOff() }.isSuccess }
        searchSwitch.assertIsOff()
        composeRule.onNodeWithText(string(R.string.settings_search_stops)).assertIsDisplayed()
        Espresso.pressBack()
        Espresso.pressBack()
        composeRule.onNode(isSearchTab(string(R.string.destination_search))).performClick()
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextInput("night")
        field.performImeAction()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.search_off_detail)), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.search_open_settings)).performClick()
        // Straight to the sources, where the switch is.
        composeRule.onNode(isScreen(string(R.string.settings_sources))).assertIsDisplayed()
        // The sources are read off the main thread again on this new page; press the switch once it holds still.
        composeRule.waitUntil(TIMEOUT) { runCatching { searchSwitch.assertIsOff() }.isSuccess }
        composeRule.waitForIdle()
        searchSwitch.performScrollTo().performClick()
        composeRule.waitUntil(TIMEOUT) { runCatching { searchSwitch.assertIsOn() }.isSuccess }
    }

    @Test
    fun soundChoicesAreSavedAndLosslessIsHonest() {
        player.state.value = UiFixtures.paused()
        openSettings()
        openPart(R.string.settings_sound)
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.sound_on_wifi)) and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasText(string(R.string.sound_on_wifi)) and hasClickAction()).performClick()
        composeRule.onNodeWithText(string(R.string.quality_lossless_none)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.quality_lossless)) and hasClickAction()).performClick()
        // Nothing here has lossless sound: the choice isn't saved, and the page that can change that opens (CLAUDE.md §7.18).
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.server_title)), TIMEOUT)
        assertEquals(QualityChoice.HIGH, runBlocking { playback.settings.first().wifiQuality })
        Espresso.pressBack()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.settings_sound)), TIMEOUT)
        composeRule.onNode(hasText(string(R.string.sound_skip_silence)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntil(TIMEOUT) { runBlocking { playback.settings.first().skipSilence } }
        composeRule.onNode(hasText(string(R.string.output_float)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.sound_skip_silence_float)), TIMEOUT)
        assertEquals(PlaybackSettings(output = OutputFormat.FLOAT_32), runBlocking { playback.settings.first() })
    }

    @Test
    fun theLibrarySaysNothingIsSavedAndLeadsToSearch() {
        player.state.value = UiFixtures.paused()
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        // The library is read from Room off the main thread, which Compose's idle wait doesn't cover.
        composeRule.waitUntil(TIMEOUT) { runCatching { composeRule.onNodeWithText(string(R.string.library_empty_title)).assertIsDisplayed() }.isSuccess }
        composeRule.onNodeWithText(string(R.string.queue_find_song)).performClick()
        composeRule.onNode(isScreen(string(R.string.destination_search))).assertIsDisplayed()
    }

    private fun darkIcons(): Boolean {
        var dark = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val window = composeRule.activity.window
            dark = WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars
        }
        return dark
    }

    private fun openSettings() {
        composeRule.openSettings(::string)
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.settings_title)), TIMEOUT)
    }

    /** From Settings' first page; its parts appear once everything has been read from disk. */
    private fun openPart(title: Int) {
        composeRule.waitUntilExactlyOneExists(hasText(string(title)) and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasText(string(title)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilExactlyOneExists(isScreen(string(title)), TIMEOUT)
    }

    private fun selected() = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)

    private fun string(@StringRes id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    /** A search source that is always healthy and finds nothing. */
    @Singleton
    class SilentCatalog @Inject constructor() : CatalogProvider {
        override val id = ProviderId("scripted")
        override val displayName = "Scripted Music"

        override suspend fun checkHealth() = ProviderHealth.Available

        override suspend fun search(query: String, types: Set<SearchType>, limit: Int) = AppResult.Success(CatalogSearchPage())
    }

    @Module
    @InstallIn(SingletonComponent::class)
    object SilentCatalogModule {
        @Provides
        @IntoSet
        fun catalog(source: SilentCatalog): CatalogProvider = source
    }

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
