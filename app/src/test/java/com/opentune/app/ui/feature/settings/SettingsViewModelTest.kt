package com.opentune.app.ui.feature.settings

import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SourceUse
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.testing.FakeDownloads
import com.opentune.app.testing.FakeLyricsRepository
import com.opentune.app.testing.InMemoryAppIcon
import com.opentune.app.testing.InMemoryAppearance
import com.opentune.app.testing.InMemoryHistorySetting
import com.opentune.app.testing.InMemoryLyricsSetting
import com.opentune.app.testing.InMemoryLyricsSources
import com.opentune.app.testing.InMemoryMusicServer
import com.opentune.app.testing.InMemoryMusicSources
import com.opentune.app.testing.InMemoryPlayHistory
import com.opentune.app.testing.InMemoryPlaybackSettings
import com.opentune.app.testing.InMemorySearchHistory
import com.opentune.app.testing.InMemorySearchedSongs
import com.opentune.app.testing.SearchFixtures.hollow
import com.opentune.app.testing.SearchFixtures.nightBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val appearance = InMemoryAppearance()
    private val sources = InMemoryMusicSources(InMemoryMusicSources.youTube(search = ProviderHealth.Available))
    private val history = InMemorySearchHistory("mira sen", "night bus home")
    private val viewModel by lazy { SettingsViewModel(appearance, sources, history, setting, plays, showLyrics, lyricsSources, lyrics, server, downloads, InMemoryPlaybackSettings(), InMemoryAppIcon(), InMemorySearchedSongs()) }
    private val server = InMemoryMusicServer()
    private val downloads = FakeDownloads(available = true)
    private val showLyrics = InMemoryLyricsSetting()
    private val lyricsSources = InMemoryLyricsSources()
    private val lyrics = FakeLyricsRepository().apply { savedSongs.value = 3 }
    private val setting = InMemoryHistorySetting()
    private val plays = InMemoryPlayHistory(hollow, nightBus)
    private val youtube = ProviderId("youtube")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `settings shows the saved look, the sources and how many searches there are`() = watching {
        val ui = viewModel.ui.value
        assertEquals(Appearance(), ui.appearance)
        assertEquals("YouTube Music", ui.sources.single().name)
        assertEquals(2, ui.recentSearches)
    }

    @Test
    fun `lyrics and each of their sources are switched, and saved words cleared`() = watching {
        assertEquals(3, viewModel.ui.value.lyrics?.savedSongs)
        viewModel.setLyricsSource(ProviderId("lrclib"), false)
        viewModel.setShowLyrics(false)
        viewModel.clearLyrics()
        runCurrent()
        val shown = checkNotNull(viewModel.ui.value.lyrics)
        assertFalse(shown.show)
        assertEquals(listOf(true, false), shown.sources.map { it.use.enabled })
        assertEquals(0, shown.savedSongs)
    }

    @Test
    fun `each look switch saves at once`() = watching {
        viewModel.setTheme(ThemeChoice.LIGHT)
        viewModel.setSolidPanels(true)
        viewModel.setLessMotion(true)
        runCurrent()
        assertEquals(Appearance(ThemeChoice.LIGHT, solidPanels = true, lessMotion = true), viewModel.ui.value.appearance)
    }

    @Test
    fun `a look that can't be saved stays as it was, without crashing`() = watching {
        appearance.failing = true
        viewModel.setTheme(ThemeChoice.DARK)
        runCurrent()
        assertEquals(ThemeChoice.SYSTEM, viewModel.ui.value.appearance?.theme)
    }

    @Test
    fun `search and playing are switched apart`() = watching {
        viewModel.setUsedForSearch(youtube, false)
        runCurrent()
        val source = viewModel.ui.value.sources.single()
        assertFalse(source.search!!.enabled)
        assertTrue(source.playing!!.enabled)
        viewModel.setUsedForPlaying(youtube, false)
        viewModel.setUsedForSearch(youtube, true)
        runCurrent()
        assertTrue(viewModel.ui.value.sources.single().search!!.enabled)
        assertFalse(viewModel.ui.value.sources.single().playing!!.enabled)
    }

    @Test
    fun `Settings lists only parts with something in them, once all is read`() = watching {
        assertEquals(emptyList<SettingsSection>(), SettingsUiState().sections)
        assertEquals(SettingsSection.entries.toList(), viewModel.ui.value.sections)
        val bare = viewModel.ui.value.copy(sources = emptyList(), lyrics = null)
        assertEquals(SettingsSection.entries - SettingsSection.LYRICS, bare.sections)
        downloads.available.value = false
        server.server.value = MusicServer("https://music.test", "sam")
        runCurrent()
        assertFalse(SettingsSection.DOWNLOADS in viewModel.ui.value.sections)
        assertEquals("https://music.test", viewModel.ui.value.server?.address)
    }

    @Test
    fun `clearing recent searches empties them`() = watching {
        viewModel.clearRecentSearches()
        runCurrent()
        assertEquals(0, viewModel.ui.value.recentSearches)
    }

    @Test
    fun `not remembering plays keeps what is there until it is cleared`() = watching {
        assertEquals(true, viewModel.ui.value.rememberPlays)
        viewModel.setRememberPlays(false)
        runCurrent()
        assertEquals(false, viewModel.ui.value.rememberPlays)
        assertEquals(2, viewModel.ui.value.recentlyPlayed)
        viewModel.clearRecentlyPlayed()
        runCurrent()
        assertEquals(0, viewModel.ui.value.recentlyPlayed)
        assertEquals(2, viewModel.ui.value.recentSearches)
    }

    @Test
    fun `a switch says what stops when nothing else does it`() {
        val on = SourceUse(true, ProviderHealth.Available)
        val off = SourceUse(false, ProviderHealth.Available)
        assertEquals(UseStatus.WORKING, on.status(listOf(on)))
        assertEquals(UseStatus.TROUBLE, SourceUse(true, ProviderHealth.Degraded("x")).status(listOf(on)))
        assertEquals(UseStatus.TROUBLE, SourceUse(true, ProviderHealth.Unavailable("x")).status(listOf(on)))
        assertEquals(UseStatus.NOT_CHECKED, SourceUse(true, ProviderHealth.Unknown).status(listOf(on)))
        assertEquals(UseStatus.OFF_NOTHING_LEFT, off.status(listOf(off)))
        assertEquals(UseStatus.OFF, off.status(listOf(off, on)))
    }

    private fun watching(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        backgroundScope.launch { viewModel.ui.collect { } }
        runCurrent()
        test()
    }
}
