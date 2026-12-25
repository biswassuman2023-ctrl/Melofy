package com.opentune.app.ui.feature.settings

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.AppIcon
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.MelofyAccount
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.MusicSource
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.model.SettingsColour
import com.opentune.app.domain.model.SourceUse
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.testing.InMemoryLyricsSources
import com.opentune.app.ui.feature.account.AccountUi
import com.opentune.app.ui.theme.DeviceEffects
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Settings through its stateless content: every switch says what it is and does what it says. */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val youtube = ProviderId("youtube")
    private val asked = mutableListOf<String>()
    private val actions = SettingsActions(
        onAppIcon = { asked += "icon $it" },
        onBack = { asked += "back" },
        onTheme = { asked += "theme $it" },
        onSolidPanels = { asked += "solid $it" },
        onLessMotion = { asked += "lessMotion $it" },
        onUseForSearch = { id, on -> asked += "search ${id.value} $on" },
        onUseForPlaying = { id, on -> asked += "playing ${id.value} $on" },
        onClearRecent = { asked += "clearRecent" },
        onLicence = { asked += "licence" },
        onRememberPlays = { asked += "remember $it" },
        onClearPlayed = { asked += "clearPlayed" },
        onServer = { asked += "server" },
        lyrics = LyricsSettingsActions(
            onShow = { asked += "lyrics $it" },
            onUse = { id, on -> asked += "${id.value} $on" },
            onClear = { asked += "clearLyrics" },
        ),
    )
    private var ui by mutableStateOf(state())
    private var section by mutableStateOf(SettingsSection.APPEARANCE)

    @Test
    fun theFirstPageLeadsToEachPartThatHasSomething() {
        val opened = mutableListOf<SettingsSection>()
        ui = state().copy(lyrics = lyrics(saved = 0), downloads = true)
        composeRule.setContent { OpenTuneTheme { SettingsMenu(ui, PaddingValues(), onBack = {}, onOpen = { opened += it }) } }
        composeRule.onNode(hasText(text(R.string.settings_title)) and isHeading()).assertIsDisplayed()
        SettingsSection.entries.forEach { composeRule.onNodeWithText(text(it.title)).performScrollTo().performClick() }
        assertEquals(SettingsSection.entries.toList(), opened)
        ui = state(sources = emptyList())
        composeRule.onNodeWithText(text(R.string.downloads_title)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.lyrics_pane)).assertDoesNotExist()
    }

    @Test
    fun theFirstPageSaysHowThingsAreSetAndWhoIsSignedIn() {
        ui = state(Appearance(theme = ThemeChoice.DARK)).copy(wifiQuality = QualityChoice.LOSSLESS, lyrics = lyrics(show = false, saved = 0))
        val who = AccountUi(AccountState.SignedIn(MelofyAccount("1", "Mira Sen"), confirmed = true))
        var account by mutableStateOf(who)
        composeRule.setContent { OpenTuneTheme { SettingsMenu(ui, PaddingValues(), onBack = {}, onOpen = {}, account = account) } }
        for (now in listOf("Mira Sen", "Lossless on Wi-Fi", "Dark theme", "YouTube Music", text(R.string.settings_off))) {
            composeRule.onNodeWithText(now).performScrollTo().assertIsDisplayed()
        }
        // A build without accounts has nothing to show there.
        account = AccountUi(AccountState.NotSetUp)
        composeRule.onNodeWithText(text(R.string.account_heading)).assertDoesNotExist()
    }

    @Test
    fun withLessMotionTheMascotStandsStillAndEverySwitchStillWorks() {
        composeRule.setContent { OpenTuneTheme(effects = EffectsPolicy(lessMotion = true)) { SettingsSectionContent(section, ui, actions, PaddingValues(), DeviceEffects(), "1.0") } }
        val before = composeRule.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        composeRule.mainClock.advanceTimeBy(5_000)
        assertTrue(before.sameAs(composeRule.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)))
        switch(R.string.settings_solid_panels).performClick()
        assertEquals(listOf("solid true"), asked)
    }

    @Test
    fun theThemeIsOneChoiceOfThreeAndEachSwitchSaysItsState() {
        show()
        composeRule.onNode(hasText(text(R.string.settings_look)) and isHeading()).assertIsDisplayed()
        option(R.string.settings_theme_system).assertIsSelected()
        option(R.string.settings_theme_dark).assertIsNotSelected()
        option(R.string.settings_theme_light).performClick()
        switch(R.string.settings_solid_panels).assertIsOff().performClick()
        switch(R.string.settings_less_motion).assertIsOff().performClick()
        option(R.string.icon_night).performScrollTo().assertIsSelected()
        option(R.string.icon_tide).performScrollTo().assertIsNotSelected().performClick()
        assertEquals(listOf("theme LIGHT", "solid true", "lessMotion true", "icon TIDE"), asked)
        composeRule.onAllNodes(role(Role.RadioButton)).assertCountEquals(3 + AppIcon.entries.size + SettingsColour.entries.size)
    }

    @Test
    fun aSwitchThePhoneOverrulesSaysSo() {
        show(device = DeviceEffects(batterySaver = true, animationsOff = true))
        composeRule.onAllNodesWithText(text(R.string.settings_phone_asks)).assertCountEquals(2)
        ui = state(Appearance(solidPanels = true, lessMotion = true))
        composeRule.onAllNodesWithText(text(R.string.settings_phone_asks)).assertCountEquals(0)
        switch(R.string.settings_solid_panels).assertIsOn()
    }

    @Test
    fun eachSourceHasTwoSwitchesWithTheirStatus() {
        show(SettingsSection.SOURCES)
        composeRule.onNode(hasText("YouTube Music") and isHeading()).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.settings_working)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.settings_not_checked)).assertIsDisplayed()
        switch(R.string.settings_use_for_search).performClick()
        switch(R.string.settings_use_for_playing).performClick()
        assertEquals(listOf("search youtube false", "playing youtube false"), asked)
    }

    @Test
    fun turningTheOnlySourceOffSaysWhatStops() {
        show(SettingsSection.SOURCES, state(sources = listOf(source(search = SourceUse(false, ProviderHealth.Available), playing = SourceUse(false, ProviderHealth.Degraded("slow"))))))
        switch(R.string.settings_use_for_search).performScrollTo().assertIsOff()
        composeRule.onNodeWithText(text(R.string.settings_search_stops)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.settings_playing_stops)).assertIsDisplayed()
        ui = state(sources = listOf(source(playing = SourceUse(true, ProviderHealth.Unavailable("down")))))
        composeRule.onNodeWithText(text(R.string.settings_trouble)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun lyricsSayWhatIsSentAndEachSourceIsSwitched() {
        show(SettingsSection.LYRICS, state().copy(lyrics = lyrics(saved = 12)))
        composeRule.onNode(hasText(text(R.string.lyrics_pane)) and isHeading()).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.settings_show_lyrics_detail)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("LRCLIB") and role(Role.Switch)).performScrollTo().assertIsOn().performClick()
        switch(R.string.settings_show_lyrics).performScrollTo().assertIsOn().performClick()
        assertEquals(listOf("lrclib false", "lyrics false"), asked)

        ui = state().copy(lyrics = lyrics(show = false, saved = 12))
        composeRule.onNodeWithText(text(R.string.settings_show_lyrics_off)).assertIsDisplayed()
        composeRule.onNodeWithText("LRCLIB").assertDoesNotExist()
    }

    @Test
    fun clearingSavedLyricsAsksFirstAndIsHiddenWithNoneSaved() {
        show(SettingsSection.LYRICS, state().copy(lyrics = lyrics(saved = 12)))
        composeRule.onNodeWithText(text(R.string.settings_clear_lyrics)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.settings_clear_lyrics_detail)).assertIsDisplayed()
        assertTrue(asked.isEmpty())
        composeRule.onNodeWithText(text(R.string.clear_queue_confirm)).performClick()
        assertEquals(listOf("clearLyrics"), asked)
        ui = state().copy(lyrics = lyrics(saved = 0))
        composeRule.onNodeWithText(text(R.string.settings_clear_lyrics)).assertDoesNotExist()
    }

    @Test
    fun withNoSourceThereIsNoSourceSwitch() {
        show(SettingsSection.SOURCES, state(sources = emptyList()))
        composeRule.onAllNodesWithText(text(R.string.settings_use_for_search)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.settings_use_for_playing)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.server_connect_one)).performClick()
        ui = ui.copy(server = MusicServer("https://music.test", "sam"))
        composeRule.onNodeWithText("https://music.test").assertIsDisplayed()
        assertEquals(listOf("server"), asked)
    }

    @Test
    fun clearingRecentSearchesAsksFirstAndWithNoneThereIsNoButton() {
        show(SettingsSection.HISTORY)
        composeRule.onNodeWithText(text(R.string.search_clear_recent)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.search_clear_recent_question)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.search_cancel)).performClick()
        assertTrue(asked.isEmpty())
        composeRule.onNodeWithText(text(R.string.search_clear_recent)).performClick()
        composeRule.onNodeWithText(text(R.string.search_clear_recent_confirm)).performClick()
        assertEquals(listOf("clearRecent"), asked)
        ui = state(recent = 0)
        composeRule.onAllNodesWithText(text(R.string.search_clear_recent)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.settings_no_recent)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun rememberingPlaysIsASwitchAndClearingThemAsksFirst() {
        show(SettingsSection.HISTORY, state().copy(rememberPlays = true, recentlyPlayed = 12))
        switch(R.string.settings_remember_plays).performScrollTo().assertIsOn().performClick()
        composeRule.onNodeWithText(text(R.string.history_clear)).performScrollTo().performClick()
        composeRule.onNodeWithText("This forgets 12 songs", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.search_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.history_clear)).performClick()
        composeRule.onNodeWithText(text(R.string.search_clear_recent_confirm)).performClick()
        assertEquals(listOf("remember false", "clearPlayed"), asked)
        ui = ui.copy(rememberPlays = false, recentlyPlayed = 0)
        switch(R.string.settings_remember_plays).assertIsOff()
        composeRule.onNodeWithText(text(R.string.settings_remember_plays_off)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.history_clear)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.settings_no_plays)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aboutShowsTheVersionAndOpensTheLicence() {
        show(SettingsSection.ABOUT)
        composeRule.onNodeWithText("1.0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.settings_licence)).performClick()
        composeRule.onNodeWithContentDescription(text(R.string.settings_back)).performClick()
        assertEquals(listOf("licence", "back"), asked)
    }

    @Test
    fun withVeryLargeTextAndLessMotionEverythingCanStillBeReached() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                OpenTuneTheme(darkTheme = false, effects = EffectsPolicy(lessMotion = true)) {
                    SettingsSectionContent(section, ui, actions, PaddingValues(), DeviceEffects(), "1.0")
                }
            }
        }
        section = SettingsSection.SOURCES
        switch(R.string.settings_use_for_playing).performScrollTo().assertIsDisplayed()
        section = SettingsSection.ABOUT
        composeRule.onNodeWithText(text(R.string.settings_licence)).performScrollTo().performClick()
        assertEquals(listOf("licence"), asked)
    }

    @Test
    fun theLicenceIsShownOrSaysItCouldNotBeRead() {
        var licence by mutableStateOf<String?>("SIL OPEN FONT LICENSE Version 1.1")
        composeRule.setContent { OpenTuneTheme { LicenceContent(licence, PaddingValues(), onBack = { asked += "back" }) } }
        composeRule.onNode(hasText(text(R.string.settings_licence)) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("SIL OPEN FONT LICENSE Version 1.1").assertIsDisplayed()
        licence = null
        composeRule.onNodeWithText(text(R.string.licence_unreadable)).assertIsDisplayed()
    }

    private fun show(part: SettingsSection = SettingsSection.APPEARANCE, first: SettingsUiState = state(), device: DeviceEffects = DeviceEffects()) {
        ui = first
        section = part
        composeRule.setContent { OpenTuneTheme(darkTheme = true) { SettingsSectionContent(section, ui, actions, PaddingValues(), device, "1.0") } }
    }

    private fun state(
        appearance: Appearance = Appearance(),
        sources: List<MusicSource> = listOf(source()),
        recent: Int = 3,
    ) = SettingsUiState(appearance, sources, recent)

    private fun source(
        search: SourceUse = SourceUse(true, ProviderHealth.Available),
        playing: SourceUse = SourceUse(true, ProviderHealth.Unknown),
    ) = MusicSource(youtube, "YouTube Music", search, playing)

    private fun lyrics(show: Boolean = true, saved: Int) =
        LyricsSettings(show, InMemoryLyricsSources().sources.value, saved)

    private fun option(id: Int) = composeRule.onNode(hasText(text(id)) and role(Role.RadioButton))

    private fun switch(id: Int) = composeRule.onNode(hasText(text(id)) and role(Role.Switch))

    private fun role(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    private fun text(id: Int) = composeRule.activity.getString(id)
}
