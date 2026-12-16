package com.opentune.app.ui.feature.lyrics

import com.opentune.app.domain.model.LyricsResult
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.testing.FakeLyricsRepository
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.InMemoryLyricsSetting
import com.opentune.app.testing.InMemoryLyricsSources
import com.opentune.app.testing.LyricsFixtures
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.hollow
import com.opentune.app.testing.UiFixtures.nightBus
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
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
class LyricsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val player = FakePlaybackController().apply { state.value = UiFixtures.playing() }
    private val lyrics = FakeLyricsRepository().apply { results[nightBus.songId] = LyricsResult.Found(LyricsFixtures.lines) }
    private val setting = InMemoryLyricsSetting()
    private val sources = InMemoryLyricsSources()
    private val viewModel by lazy { LyricsViewModel(player, lyrics, setting, sources) }
    private val ui get() = viewModel.ui.value

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `no source hears of a song until the player is opened`() = watching {
        advanceTimeBy(5_000)
        assertTrue(lyrics.asked.isEmpty())
        open()
        assertEquals(nightBus.songId, ui.songId)
        assertEquals(LyricsFixtures.lines, (ui.stage as LyricsStage.Ready).lyrics)
        assertEquals(4.minutes, lyrics.asked.single().duration)
    }

    @Test
    fun `a moving position asks nothing again`() = watching {
        open()
        repeat(5) {
            player.state.value = player.state.value.copy(position = it.seconds, duration = 240_013.milliseconds)
            advanceTimeBy(1_000)
        }
        assertEquals(1, lyrics.asked.size)
    }

    @Test
    fun `saved words are there at once`() = watching {
        lyrics.saved[nightBus.songId] = LyricsResult.Found(LyricsFixtures.words)
        viewModel.setPlayerOpen(true)
        runCurrent()
        assertTrue(ui.stage is LyricsStage.Ready)
        assertTrue(lyrics.asked.isEmpty())
    }

    @Test
    fun `the next song's words replace the last one's, and skipped songs aren't asked about`() = watching {
        open()
        val rose = UiFixtures.entry("rose", "Rosewater", "Idris")
        player.state.value = UiFixtures.playing(nightBus, hollow, rose, index = 1)
        runCurrent()
        assertEquals("the old words go at once", LyricsStage.Loading, ui.stage)
        player.state.value = UiFixtures.playing(nightBus, hollow, rose, index = 2)
        advanceTimeBy(1_000)
        assertEquals(listOf("bus", "rose"), lyrics.asked.map { it.songId.value })
        assertEquals(LyricsStage.NotFound, ui.stage)
    }

    @Test
    fun `an answer that comes after the song has gone is dropped`() = watching {
        val hold = CompletableDeferred<Unit>()
        lyrics.hold = hold
        open()
        player.state.value = UiFixtures.playing(index = 1)
        runCurrent()
        hold.complete(Unit)
        advanceTimeBy(1_000)
        assertEquals(hollow.songId, ui.songId)
        assertEquals(LyricsStage.NotFound, ui.stage)
    }

    @Test
    fun `switched off, or with every source off, nothing is asked or shown`() = watching {
        setting.setShowLyrics(false)
        open()
        assertEquals(LyricsStage.Off, ui.stage)
        listOf("unison", "lrclib").forEach { sources.setEnabled(ProviderId(it), false) }
        setting.setShowLyrics(true)
        advanceTimeBy(1_000)
        assertEquals(LyricsStage.Off, ui.stage)
        assertTrue(lyrics.asked.isEmpty())
    }

    @Test
    fun `trying again asks again`() = watching {
        lyrics.results[nightBus.songId] = LyricsResult.Unreachable
        open()
        assertEquals(LyricsStage.Unreachable, ui.stage)
        lyrics.results[nightBus.songId] = LyricsResult.Instrumental
        viewModel.retry()
        advanceTimeBy(1_000)
        assertEquals(LyricsStage.Instrumental, ui.stage)
    }

    @Test
    fun `the words' shift is saved for the song, within limits`() = watching {
        open()
        repeat(3) {
            viewModel.shiftWords(LyricsViewModel.OFFSET_STEP)
            runCurrent()
        }
        assertEquals(300.milliseconds, ui.offset)
        viewModel.shiftWords(-20.seconds)
        runCurrent()
        assertEquals(-LyricsViewModel.LARGEST_OFFSET, ui.offset)
        viewModel.shiftWords(Duration.ZERO)
        runCurrent()
        assertEquals(Duration.ZERO, ui.offset)
    }

    private fun TestScope.open() {
        viewModel.setPlayerOpen(true)
        advanceTimeBy(1_000)
    }

    private fun watching(check: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        backgroundScope.launch { viewModel.ui.collect { } }
        runCurrent()
        check()
    }
}
