package com.opentune.app.ui.feature.home

import com.opentune.app.domain.model.Discovery
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.model.FavouriteSong
import com.opentune.app.domain.model.PlayedSong
import com.opentune.app.testing.FakeDiscovery
import com.opentune.app.testing.FakeDownloads
import com.opentune.app.testing.InMemoryFavourites
import com.opentune.app.testing.InMemoryPlayHistory
import com.opentune.app.testing.InMemoryPlaylists
import com.opentune.app.testing.MutableClock
import com.opentune.app.testing.SearchFixtures.song
import com.opentune.app.ui.light.CoverLightSource
import java.time.Instant
import java.time.ZoneId
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val history = InMemoryPlayHistory()
    private val favourites = InMemoryFavourites()
    private val asked = mutableListOf<String>()
    private val discovery = FakeDiscovery()

    // Friday 18 December 2026, 16:50 in Kolkata.
    private val clock = MutableClock(Instant.parse("2026-12-18T11:20:00Z"))
    private val viewModel by lazy {
        HomeViewModel(clock, history, favourites, InMemoryPlaylists(), FakeDownloads(), CoverLightSource { asked += it; null }, discovery).also { it.zone = ZoneId.of("Asia/Kolkata") }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the greeting uses the phone's time zone and moves on while Home is open`() = watching {
        assertEquals(DayPart.AFTERNOON, viewModel.ui.value.greeting)
        clock.advance(15.minutes)
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(DayPart.EVENING, viewModel.ui.value.greeting)
    }

    @Test
    fun `home shows the most played and the recent songs from the library`() = watching {
        history.all.value = listOf(
            PlayedSong(song("a", "Night Bus Home"), Instant.ofEpochSecond(10), 14),
            PlayedSong(song("b", "Hollow"), Instant.ofEpochSecond(20), 1),
        )
        runCurrent()
        val stage = viewModel.ui.value.stage as HomeStage.Ready
        assertEquals(listOf("Night Bus Home"), stage.featured.map { it.song.title })
        assertEquals(listOf("Hollow"), stage.recent.map { it.title })
    }

    @Test
    fun `nothing played is empty`() = watching {
        assertEquals(HomeStage.Empty(DiscoveryGap.NO_SOURCE), viewModel.ui.value.stage)
    }

    @Test
    fun `a history that can't be read fails, and Try again reads it again`() = watching {
        history.failing = true
        viewModel.retry()
        runCurrent()
        assertEquals(HomeStage.Failed, viewModel.ui.value.stage)
        history.failing = false
        viewModel.retry()
        runCurrent()
        assertEquals(HomeStage.Empty(DiscoveryGap.NO_SOURCE), viewModel.ui.value.stage)
    }

    @Test
    fun `a new listener's carousel is songs to discover, and Try again asks for them again`() = watching {
        discovery.state.value = Discovery.Found(listOf(song("d1", "First", cover = "c1"), song("d2", "Second", cover = "c2")))
        runCurrent()
        val stage = viewModel.ui.value.stage as HomeStage.Ready
        assertEquals(listOf("First", "Second"), stage.featured.map { it.song.title })
        assertEquals(setOf(FeaturedReason.Discover), stage.featured.map { it.reason }.toSet())
        viewModel.retry()
        assertEquals(1, discovery.retries)
    }

    @Test
    fun `a returning listener's Home never asks for songs to discover`() = watching {
        favourites.all.value = listOf("a", "b", "c").map { FavouriteSong(song(it, "Song $it"), Instant.ofEpochSecond(1)) }
        runCurrent()
        assertTrue(viewModel.ui.value.stage is HomeStage.Ready)
        assertEquals(0, discovery.state.subscriptionCount.value)
    }

    @Test
    fun `the card in view has its cover's light loaded`() = runTest(dispatcher) {
        backgroundScope.launch { viewModel.cardLight.collect {} }
        viewModel.onCardShown("https://covers/a.jpg")
        runCurrent()
        assertEquals(listOf("https://covers/a.jpg"), asked)
    }

    private fun watching(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        backgroundScope.launch { viewModel.ui.collect {} }
        runCurrent()
        test()
    }
}
