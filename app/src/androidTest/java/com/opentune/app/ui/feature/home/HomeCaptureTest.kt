package com.opentune.app.ui.feature.home

import android.graphics.Bitmap
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.MusicSourcesRepository
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.controller.QueueEntry
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.api.StreamInfo
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.glass.SpecimenCovers
import com.opentune.app.ui.isTab
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.io.File
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Saves pictures of Home, Library, Settings and the licence in the real app, both themes, to the
 * app's `files/captures/`. Skipped unless run with `-e melofyCapture true` (optional
 * `-e melofyCaptureTag <name>`). The music source in Settings is a stand-in under YouTube's id and
 * name, so the page looks as it does in the running app; it contacts nothing.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HomeCaptureTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository
    @Inject lateinit var sources: MusicSourcesRepository
    @Inject lateinit var catalogue: ProviderRegistry

    private val device = InstrumentationRegistry.getInstrumentation()
    private var prefix = ""

    @Test
    fun captureHomeLibraryAndSettings() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyCapture") == "true")
        hilt.inject()
        catalogue.reportHealth(YOUTUBE, ProviderHealth.Available)
        val covers = SpecimenCovers(device.targetContext).songs
        val songs = covers.mapIndexed { index, song -> UiFixtures.entry("s$index", song.title, song.artist, song.cover) }
        val tag = InstrumentationRegistry.getArguments().getString("melofyCaptureTag")?.let { "$it-" } ?: ""
        for (theme in listOf(ThemeChoice.DARK, ThemeChoice.LIGHT)) {
            runBlocking { appearance.update { it.copy(theme = theme) } }
            prefix = "home-$tag${theme.name.lowercase()}"
            states(songs)
        }
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.SYSTEM) } }
    }

    private fun states(songs: List<QueueEntry>) {
        val all = songs.toTypedArray()
        show("00-left-at", UiFixtures.paused(*all, index = 1).copy(position = 98.seconds))
        show("01-playing", UiFixtures.playing(*all, index = 2))
        show("02-shuffled", UiFixtures.playing(*all, index = 0).copy(shuffleEnabled = true))
        show("03-last-song", UiFixtures.paused(*all, index = all.lastIndex).copy(position = 0.seconds))
        show("04-finding", UiFixtures.playing(*all, index = 3).copy(status = PlayerStatus.BUFFERING, isPlaying = false))
        show("05-no-cover-long-title", UiFixtures.paused(UiFixtures.entry("long", "A Very Long Song Title That Has To Shorten Somewhere", "Maren Vale"), songs[0]))
        show("06-empty", UiFixtures.nothingQueued())

        composeRule.onNode(isTab(text(R.string.destination_library))).performClick()
        settle(); shoot("07-library")
        player.state.value = UiFixtures.paused(*all, index = 1)
        settle(); shoot("08-library-with-song")
        composeRule.onNode(isTab(text(R.string.destination_home))).performClick()
        settle()

        composeRule.onNodeWithContentDescription(text(R.string.home_settings)).performClick()
        settle(); shoot("09-settings")
        composeRule.onNode(hasText(text(R.string.settings_sound)) and hasClickAction()).performScrollTo().performClick()
        settle()
        shoot("10-settings-sound")
        Espresso.pressBack()
        settle()
        composeRule.onNode(hasText(text(R.string.settings_look)) and hasClickAction()).performScrollTo().performClick()
        settle()
        shoot("10-settings-look")
        Espresso.pressBack()
        settle()
        composeRule.onNode(hasText(text(R.string.settings_sources)) and hasClickAction()).performScrollTo().performClick()
        settle()
        runBlocking { sources.setUsedForSearch(YOUTUBE, false) }
        composeRule.onNode(hasText(text(R.string.settings_use_for_search)) and hasClickAction()).performScrollTo()
        settle(); shoot("11-settings-search-off")
        Espresso.pressBack()
        Espresso.pressBack()
        composeRule.onNode(isTab(text(R.string.destination_search))).performClick()
        composeRule.onNode(hasSetTextAction()).run {
            performTextInput("night")
            performImeAction()
        }
        settle(); shoot("12-search-off-open-settings")
        composeRule.onNode(hasSetTextAction()).performTextClearance()
        Espresso.pressBack()
        runBlocking { sources.setUsedForSearch(YOUTUBE, true) }
        composeRule.onNode(isTab(text(R.string.destination_home))).performClick()
        settle()
        composeRule.onNodeWithContentDescription(text(R.string.home_settings)).performClick()
        settle()
        composeRule.onNode(hasText(text(R.string.settings_about)) and hasClickAction()).performScrollTo().performClick()
        settle()
        composeRule.onNodeWithText(text(R.string.settings_licence)).performScrollTo().performClick()
        settle(); shoot("13-licence")
        Espresso.pressBack()
        Espresso.pressBack()
        Espresso.pressBack()
        settle()
    }

    private fun show(name: String, state: PlaybackState) {
        player.state.value = state
        settle()
        shoot(name)
    }

    private fun settle() {
        composeRule.waitForIdle()
        Thread.sleep(SETTLE_MILLIS)
    }

    private fun shoot(name: String) {
        val image = generateSequence { device.uiAutomation.takeScreenshot() }.take(TRIES).firstNotNullOf { it }
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "$prefix-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun text(id: Int) = composeRule.activity.getString(id)

    /** Stands in for YouTube Music in Settings: same id and name, finds and plays nothing. */
    class StandInCatalog : CatalogProvider {
        override val id = YOUTUBE
        override val displayName = "YouTube Music"
        override suspend fun checkHealth() = ProviderHealth.Available
        override suspend fun search(query: String, types: Set<SearchType>, limit: Int) = AppResult.Success(CatalogSearchPage())
    }

    class StandInPlayback : PlaybackProvider {
        override val id = YOUTUBE
        override val displayName = "YouTube Music"
        override suspend fun checkHealth() = ProviderHealth.Available
        override fun canPlay(ref: ProviderRef) = false
        override suspend fun resolve(ref: ProviderRef, quality: AudioQuality): AppResult<StreamInfo> = AppResult.Failure(AppError.NotFound)
    }

    @Module
    @InstallIn(SingletonComponent::class)
    object StandInModule {
        @Provides
        @IntoSet
        fun catalog(): CatalogProvider = StandInCatalog()

        @Provides
        @IntoSet
        fun playback(): PlaybackProvider = StandInPlayback()
    }

    private companion object {
        val YOUTUBE = ProviderId("youtube")
        const val SETTLE_MILLIS = 2_000L
        const val TRIES = 5
    }
}
