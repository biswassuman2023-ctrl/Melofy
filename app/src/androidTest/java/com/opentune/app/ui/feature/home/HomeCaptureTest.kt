package com.opentune.app.ui.feature.home

import android.graphics.Bitmap
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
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
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.Discovery
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.model.artistLine
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.testing.FakeDiscovery
import com.opentune.app.testing.SearchFixtures
import kotlinx.coroutines.flow.first
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.MusicSourcesRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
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
import com.opentune.app.ui.glass.SpecimenSong
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.isSearchButton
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
    @Inject lateinit var history: PlayHistoryRepository
    @Inject lateinit var database: OpenTuneDatabase
    @Inject lateinit var discovery: FakeDiscovery
    @Inject lateinit var favourites: FavouritesRepository
    @Inject lateinit var playlists: UserPlaylistRepository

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
            runBlocking { history.clear() }
            player.state.value = UiFixtures.nothingQueued()
            settle(); shoot("00-nothing-played")
            played(covers)
            states(songs)
        }
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.SYSTEM) } }
    }

    /**
     * A new listener's Home: songs to discover (stand-in covers), one and two of them, offline,
     * failed and loading; a few songs of their own topped up; and the Library's missing covers and
     * its list scrolled under the dock.
     */
    @Test
    fun captureDiscovery() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyCapture") == "true")
        hilt.inject()
        val covers = SpecimenCovers(device.targetContext).songs.filter { it.cover != null }
        val found = covers.mapIndexed { index, it -> SearchFixtures.song("d$index", it.title, it.artist, cover = it.cover) }
        runBlocking {
            (found.map { it.id.value } + "quiet").forEach { database.songIdentityDao().insert(SongIdentityEntity(it, "test", "ref-$it")) }
        }
        val tag = InstrumentationRegistry.getArguments().getString("melofyCaptureTag")?.let { "$it-" } ?: ""
        for (theme in listOf(ThemeChoice.DARK, ThemeChoice.LIGHT)) {
            runBlocking { appearance.update { it.copy(theme = theme) } }
            prefix = "discover-$tag${theme.name.lowercase()}"
            player.state.value = UiFixtures.nothingQueued()
            discovery.state.value = Discovery.Found(found + found.mapIndexed { index, it -> it.copy(id = SongId("e$index"), title = it.title + " (Live)") })
            settle(); shoot("20-discover")
            composeRule.onNode(hasContentDescription("Song 1 of", substring = true)).performTouchInput { swipeLeft() }
            settle(); shoot("21-discover-second-card")
            composeRule.onNode(hasText(text(R.string.home_discover_more))).performScrollTo()
            settle(); shoot("22-discover-more")
            player.state.value = UiFixtures.paused(UiFixtures.entry("d1", found[1].title, found[1].artistLine, covers[1].cover), index = 0)
            settle(); shoot("23-discover-with-song")
            player.state.value = UiFixtures.nothingQueued()
            discovery.state.value = Discovery.Found(found.take(1))
            settle(); shoot("24-discover-one")
            discovery.state.value = Discovery.Found(found.take(2))
            settle(); shoot("25-discover-two")
            discovery.state.value = Discovery.Missing(DiscoveryGap.OFFLINE)
            settle(); shoot("26-offline")
            discovery.state.value = Discovery.Missing(DiscoveryGap.FAILED)
            settle(); shoot("27-failed")
            discovery.state.value = Discovery.Loading
            settle(); shoot("28-loading")
            discovery.state.value = Discovery.Found(found)
            runBlocking { favourites.add(SongDetails(SongId("quiet"), "Quiet Hours", "Maren Vale")) }
            settle(); shoot("29-one-favourite-topped-up")
            composeRule.onNode(isTab(text(R.string.destination_library))).performClick()
            runBlocking { playlists.create("Walks", SongDetails(SongId("quiet"), "Quiet Hours", "Maren Vale")) }
            settle(); shoot("30-library-missing-covers")
            runBlocking { found.take(8).forEach { history.record(SongDetails(it.id, it.title, it.artistLine, artworkUrl = it.artwork?.url)) } }
            player.state.value = UiFixtures.paused(UiFixtures.entry("d1", found[1].title, found[1].artistLine, covers[1].cover), index = 0)
            settle()
            composeRule.onNode(isScreen(text(R.string.destination_library))).performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.35f) }
            settle(); shoot("31-library-scrolled-under-dock")
            composeRule.onNode(isTab(text(R.string.destination_home))).performClick()
            runBlocking {
                history.clear()
                favourites.remove(SongId("quiet"))
                playlists.playlists().first().getOrNull().orEmpty().forEach { playlists.delete(it.id) }
            }
            settle()
        }
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.SYSTEM) } }
    }

    private fun states(songs: List<QueueEntry>) {
        val all = songs.toTypedArray()
        show("01-played-nothing-queued", UiFixtures.nothingQueued())
        show("02-paused", UiFixtures.paused(*all, index = 1).copy(position = 98.seconds))
        show("03-playing", UiFixtures.playing(*all, index = 2))
        composeRule.onNode(hasContentDescription("Song 1 of", substring = true)).performTouchInput { swipeLeft() }
        settle(); shoot("04-second-card")
        composeRule.onNode(hasText(text(R.string.home_play_all))).performScrollTo()
        settle(); shoot("05-scrolled")
        composeRule.onNode(hasContentDescription(text(R.string.your_melofy)) and hasClickAction()).performScrollTo().performClick()
        settle(); shoot("06-your-melofy")
        Espresso.pressBack()
        show("06b-finding", UiFixtures.playing(*all, index = 3).copy(status = PlayerStatus.BUFFERING, isPlaying = false))

        composeRule.onNode(isTab(text(R.string.destination_library))).performClick()
        settle(); shoot("07-library")
        player.state.value = UiFixtures.paused(*all, index = 1)
        settle(); shoot("08-library-with-song")
        composeRule.onNode(isTab(text(R.string.destination_home))).performClick()
        settle()

        composeRule.onNode(isTab(text(R.string.destination_settings))).performClick()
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
        composeRule.onNode(isSearchButton(text(R.string.destination_search))).performClick()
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
        composeRule.onNode(isTab(text(R.string.destination_settings))).performClick()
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

    /** The specimen songs played: the first six a few times each (the carousel), the rest once. */
    private fun played(covers: List<SpecimenSong>) = runBlocking {
        covers.forEachIndexed { index, song ->
            val id = "s$index"
            database.songIdentityDao().insert(SongIdentityEntity(id, "test", "ref-$id"))
            repeat(if (index < 6) 8 - index else 1) { history.record(SongDetails(SongId(id), song.title, song.artist, artworkUrl = song.cover)) }
            Thread.sleep(5)
        }
        database.songIdentityDao().insert(SongIdentityEntity("long", "test", "ref-long"))
        history.record(SongDetails(SongId("long"), "A Very Long Song Title That Has To Shorten Somewhere", "Maren Vale"))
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
