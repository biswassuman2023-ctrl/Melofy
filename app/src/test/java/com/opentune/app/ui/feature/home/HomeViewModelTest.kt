package com.opentune.app.ui.feature.home

import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.MutableClock
import com.opentune.app.testing.UiFixtures
import java.time.DayOfWeek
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val player = FakePlaybackController()

    // Thursday 10 December 2026, 16:50 in Kolkata.
    private val clock = MutableClock(Instant.parse("2026-12-10T11:20:00Z"))
    private val viewModel by lazy { HomeViewModel(player, clock).also { it.zone = ZoneId.of("Asia/Kolkata") } }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the greeting uses the phone's time zone and moves on while Home is open`() = watching {
        assertEquals(Greeting(DayOfWeek.THURSDAY, DayPart.AFTERNOON), viewModel.ui.value.greeting)
        clock.advance(15.minutes)
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(Greeting(DayOfWeek.THURSDAY, DayPart.EVENING), viewModel.ui.value.greeting)
    }

    @Test
    fun `home shows the queue's song once playback answers`() = watching {
        player.state.value = UiFixtures.paused()
        runCurrent()
        val stage = viewModel.ui.value.stage as HomeStage.Listening
        assertEquals("Night Bus Home", stage.song.title)
        assertEquals("Hollow", (stage.next as HomeNext.InOrder).covers.single().title)
    }

    @Test
    fun `play is playback's own play and pause`() = watching {
        player.state.value = UiFixtures.paused()
        runCurrent()
        viewModel.togglePlay()
        runCurrent()
        assertEquals(listOf("playPause"), player.commands)
    }

    @Test
    fun `nothing queued gives the first visit, after the wait`() = watching {
        player.state.value = UiFixtures.nothingQueued()
        runCurrent()
        assertEquals(HomeStage.Loading, viewModel.ui.value.stage)
        advanceTimeBy(600)
        runCurrent()
        assertEquals(HomeStage.Empty, viewModel.ui.value.stage)
    }

    private fun watching(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        backgroundScope.launch { viewModel.ui.collect { } }
        runCurrent()
        test()
    }
}
