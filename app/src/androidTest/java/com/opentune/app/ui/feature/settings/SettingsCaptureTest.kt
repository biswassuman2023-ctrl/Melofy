package com.opentune.app.ui.feature.settings

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.R
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.AppIcon
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.MelofyAccount
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.model.SyncExtras
import com.opentune.app.domain.model.SyncState
import com.opentune.app.domain.model.SyncStatus
import com.opentune.app.testing.InMemoryLyricsSources
import com.opentune.app.testing.InMemoryMusicSources
import com.opentune.app.ui.feature.about.AboutContent
import com.opentune.app.ui.feature.about.AndroidOtherApps
import com.opentune.app.ui.feature.about.MelofyBuild
import com.opentune.app.ui.feature.account.AccountActions
import com.opentune.app.ui.feature.account.AccountUi
import com.opentune.app.ui.theme.DeviceEffects
import com.opentune.app.ui.theme.OpenTuneTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pictures of every page of Settings in both themes, and of the mascot frame by frame, in
 * `files/captures/`. Skipped unless run by hand with `-e melofyCapture true`; `-e melofyTurned true`
 * turns the window. Everything shown is made up.
 */
@RunWith(AndroidJUnit4::class)
class SettingsCaptureTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val arguments = InstrumentationRegistry.getArguments()
    private val turned = arguments.getString("melofyTurned") == "true"
    private val padding = if (turned) PaddingValues(start = 40.dp, top = 28.dp, bottom = 48.dp) else PaddingValues(top = 48.dp, bottom = 48.dp)
    private var dark by mutableStateOf(true)
    private var page by mutableStateOf("menu")
    private val folder by lazy { File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "captures").apply { mkdirs() } }

    private val ui = SettingsUiState(
        appearance = Appearance(),
        sources = listOf(InMemoryMusicSources.youTube()),
        recentSearches = 3,
        rememberPlays = true,
        recentlyPlayed = 12,
        lyrics = LyricsSettings(true, InMemoryLyricsSources().sources.value, 8),
        downloads = true,
        wifiQuality = QualityChoice.HIGH,
    )
    private val account = AccountUi(
        AccountState.SignedIn(MelofyAccount("1", "Mira Sen", "mira@example.com"), confirmed = true),
        sync = SyncStatus(SyncState.SYNCED, extras = SyncExtras(settings = true)),
    )

    @Before
    fun onlyByHand() {
        assumeTrue(arguments.getString("melofyCapture") == "true")
        composeRule.activityRule.scenario.onActivity {
            it.enableEdgeToEdge()
            if (turned) it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        composeRule.waitForIdle()
    }

    @Test
    fun capturePages() {
        start()
        for (theme in listOf(true, false)) for (name in listOf("menu", "look", "sound", "sources", "library", "downloads", "lyrics", "history", "about", "account", "server", "connected")) {
            dark = theme
            page = name
            composeRule.mainClock.advanceTimeBy(1_900)
            shoot(name)
            if (name != "menu") continue
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.mainClock.advanceTimeBy(1_600)
            shoot("menu-end")
        }
    }

    @Test
    fun captureLargeText() {
        start(fontScale = 1.6f)
        for (name in listOf("menu", "sources", "look")) {
            page = name
            composeRule.mainClock.advanceTimeBy(1_900)
            shoot("large-$name")
        }
    }

    /** Waking, idling, hopping, being happy, and a switch's nod: every 50 ms. */
    @Test
    fun filmTheMascot() {
        start()
        film("wake", if (arguments.getString("melofyShort") == "true") 1 else 18)
        composeRule.mainClock.advanceTimeBy(1_500)
        film("idle", if (arguments.getString("melofyShort") == "true") 1 else 12, step = 250)
        composeRule.onNode(hasText(text(R.string.settings_sound))).performClick()
        film("hop", 18)
        composeRule.mainClock.advanceTimeBy(1_500)
        composeRule.onRoot().performTouchInput { down(center.copy(x = width * 0.7f, y = height * 0.25f)); up() }
        film("happy", 24, step = 60)
        page = "look"
        film("peek", 18)
        composeRule.mainClock.advanceTimeBy(1_500)
        composeRule.onNode(hasText(text(R.string.settings_less_motion))).performClick()
        film("switch", 18)
    }

    private fun start(fontScale: Float = 1f) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale)) { OpenTuneTheme(darkTheme = dark) { key(page, dark) { Page() } } }
        }
    }

    @Composable
    private fun Page() {
        val server = MusicServer("https://music.example.com", "sam")
        var look by androidx.compose.runtime.remember { mutableStateOf(ui) }
        val section = mapOf("look" to SettingsSection.APPEARANCE, "sources" to SettingsSection.SOURCES, "lyrics" to SettingsSection.LYRICS, "history" to SettingsSection.HISTORY)[page]
        when (page) {
            "menu" -> SettingsMenu(ui, padding, {}, {}, account = account)
            "sound" -> SoundContent(SoundUiState(PlaybackSettings(skipSilence = true), hasEqualizer = true), SoundActions(), padding)
            "library" -> LibraryFilesContent(LibraryFilesUi(told = CopyTask.SAVE_COPY to FileOutcome.DONE), padding, LibraryFilesActions({}, {}, {}, {}))
            "downloads" -> DownloadSettingsContent(DownloadSettingsUi(false, 41, 1_200_000_000), padding, {}, {}, {})
            "account" -> AccountSettingsContent(account, AccountActions(), padding, {})
            "server" -> MusicServerContent(MusicServerUiState(known = true), padding, ServerActions())
            "connected" -> MusicServerContent(MusicServerUiState(true, server, check = ServerCheck.Answers, quality = PlaybackSettings()), padding, ServerActions())
            "about" -> AboutContent(MelofyBuild(), padding, {}, {}, AndroidOtherApps(composeRule.activity))
            else -> SettingsSectionContent(checkNotNull(section), look, SettingsActions({}, {}, {}, { on -> look = look.copy(appearance = look.appearance?.copy(lessMotion = on)) }, { _, _ -> }, { _, _ -> }, {}), padding, DeviceEffects())
        }
    }

    private fun film(name: String, frames: Int, step: Long = 50) = repeat(frames) {
        composeRule.mainClock.advanceTimeBy(step)
        shoot("film-$name-%02d".format(it), small = true)
    }

    private fun shoot(name: String, small: Boolean = false) {
        val picture = composeRule.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val saved = if (small) Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height * 45 / 100) else picture
        File(folder, "settings-${if (dark) "dark" else "light"}-${if (turned) "turned-" else ""}$name.png").outputStream().use { saved.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun text(id: Int) = composeRule.activity.getString(id)
}
