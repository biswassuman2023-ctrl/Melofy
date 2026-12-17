package com.opentune.app.ui.feature.home

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.hollow
import com.opentune.app.testing.UiFixtures.nightBus
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.isTab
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

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun withNothingQueuedFindASongOpensSearch() {
        player.state.value = UiFixtures.nothingQueued()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.home_empty_title)), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.queue_find_song)).performClick()
        composeRule.onNode(isScreen(string(R.string.destination_search))).assertIsDisplayed()
    }

    @Test
    fun theSearchEntryOpensSearchReadyToType() {
        player.state.value = UiFixtures.paused()
        composeRule.onNode(hasText(string(R.string.search_field_hint)) and hasClickAction()).performClick()
        composeRule.onNode(isScreen(string(R.string.destination_search))).assertIsDisplayed()
        composeRule.waitUntilExactlyOneExists(hasSetTextAction() and isFocused(), TIMEOUT)
    }

    @Test
    fun upNextOpensTheQueueOverThePlayer() {
        player.state.value = UiFixtures.paused(nightBus, hollow)
        composeRule.waitUntilExactlyOneExists(hasContentDescription("Hollow") and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasContentDescription("Hollow") and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.queue_pane)), TIMEOUT)
        Espresso.pressBack()
        composeRule.onNode(isScreen(string(R.string.player_pane))).assertIsDisplayed()
    }

    @Test
    fun playOnHomeIsPlaybacksOwnPlay() {
        player.state.value = UiFixtures.paused()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.home_left_at, "1:00")), TIMEOUT)
        // Home's Play sits in the hero, above the dock's own.
        val plays = composeRule.onAllNodes(hasContentDescription(string(R.string.player_play)) and hasClickAction())
        val highest = plays.fetchSemanticsNodes().indices.minBy { plays[it].fetchSemanticsNode().boundsInRoot.top }
        plays[highest].performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("playPause"), player.commands)
    }

    @Test
    fun overTheDarkenedCoverTheStatusBarIconsAreWhiteInTheLightTheme() {
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.LIGHT) } }
        player.state.value = UiFixtures.nothingQueued()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.home_empty_title)), TIMEOUT)
        composeRule.waitUntil(TIMEOUT) { darkIcons() }
        player.state.value = UiFixtures.paused()
        composeRule.waitUntil(TIMEOUT) { !darkIcons() }
        // They stay white, and go back to dark once Home shows no cover.
        Thread.sleep(1_500)
        composeRule.waitForIdle()
        assertEquals(false, darkIcons())
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        composeRule.waitUntil(TIMEOUT) { darkIcons() }
    }

    @Test
    fun theIconsStayWhiteWhenTheThemeChangesUnderTheCover() {
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.DARK) } }
        player.state.value = UiFixtures.paused()
        composeRule.waitUntil(TIMEOUT) { !darkIcons() }
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.LIGHT) } }
        composeRule.waitUntil(TIMEOUT) { runBlocking { appearance.appearance.first().theme } == ThemeChoice.LIGHT }
        Thread.sleep(2_000)
        composeRule.waitForIdle()
        assertEquals(false, darkIcons())
    }

    @Test
    fun settingsOpensWithoutTheDockAndBackReturnsHome() {
        player.state.value = UiFixtures.paused()
        openSettings()
        composeRule.onNode(isTab(string(R.string.destination_library))).assertDoesNotExist()
        Espresso.pressBack()
        composeRule.onNode(isScreen(string(R.string.destination_home))).assertIsDisplayed()
        composeRule.onNode(isTab(string(R.string.destination_library))).assertIsDisplayed()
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
        composeRule.onNode(isTab(string(R.string.destination_search))).performClick()
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextInput("night")
        field.performImeAction()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.search_off_detail)), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.search_open_settings)).performClick()
        // Straight to the sources, where the switch is.
        composeRule.onNode(isScreen(string(R.string.settings_sources))).assertIsDisplayed()
        searchSwitch.performScrollTo().performClick()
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
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.sound_lossless_missing)), TIMEOUT)
        assertEquals(QualityChoice.LOSSLESS, runBlocking { playback.settings.first().wifiQuality })
        composeRule.onNode(hasText(string(R.string.sound_skip_silence)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntil(TIMEOUT) { runBlocking { playback.settings.first().skipSilence } }
        composeRule.onNode(hasText(string(R.string.output_float)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.sound_skip_silence_float)), TIMEOUT)
        assertEquals(PlaybackSettings(wifiQuality = QualityChoice.LOSSLESS, output = OutputFormat.FLOAT_32), runBlocking { playback.settings.first() })
    }

    @Test
    fun theLibrarySaysNothingIsSavedAndLeadsToSearch() {
        player.state.value = UiFixtures.paused()
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        composeRule.onNodeWithText(string(R.string.library_empty_title)).assertIsDisplayed()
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
        composeRule.onNodeWithContentDescription(string(R.string.home_settings)).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.settings_title)), TIMEOUT)
    }

    /** From Settings' first page; its parts appear once everything has been read from disk. */
    private fun openPart(title: Int) {
        composeRule.waitUntilExactlyOneExists(hasText(string(title)) and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasText(string(title)) and hasClickAction()).performScrollTo().performClick()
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
