package com.opentune.app.ui.feature.home

import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.entry
import com.opentune.app.testing.UiFixtures.hollow
import com.opentune.app.testing.UiFixtures.nightBus
import com.opentune.app.testing.UiFixtures.problem
import java.time.DayOfWeek
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeStageTest {

    private val undertow = entry("undertow", "Undertow", "Harbour Youth")
    private val rosewater = entry("rose", "Rosewater", "Sable")
    private val rain = entry("rain", "After the Rain", "Mira Sen")

    @Test
    fun `the greeting follows the parts of the day, and the small hours belong to the night before`() {
        fun at(day: Int, hour: Int) = greetingAt(ZonedDateTime.of(2026, 12, day, hour, 30, 0, 0, ZoneOffset.UTC))
        // 10 December 2026 is a Thursday.
        assertEquals(Greeting(DayOfWeek.THURSDAY, DayPart.MORNING), at(10, 5))
        assertEquals(Greeting(DayOfWeek.THURSDAY, DayPart.MORNING), at(10, 11))
        assertEquals(Greeting(DayOfWeek.THURSDAY, DayPart.AFTERNOON), at(10, 12))
        assertEquals(Greeting(DayOfWeek.THURSDAY, DayPart.EVENING), at(10, 17))
        assertEquals(Greeting(DayOfWeek.THURSDAY, DayPart.NIGHT), at(10, 21))
        assertEquals(Greeting(DayOfWeek.THURSDAY, DayPart.NIGHT), at(11, 2))
        assertEquals(Greeting(DayOfWeek.FRIDAY, DayPart.MORNING), at(11, 5))
    }

    @Test
    fun `nothing is claimed before playback answers`() {
        assertNull(PlaybackState().toHomeStage())
        assertNull(UiFixtures.playing().copy(connection = ConnectionStatus.CONNECTING).toHomeStage())
        assertEquals(HomeStage.Empty, UiFixtures.nothingQueued().toHomeStage())
    }

    @Test
    fun `a paused song says where it was left, to the second`() {
        val stage = UiFixtures.paused().copy(position = 98_700.milliseconds).toHomeStage() as HomeStage.Listening
        assertEquals(NowState.Paused(98.seconds), stage.now)
        assertEquals(SongId("bus"), stage.song.id)
    }

    @Test
    fun `playing, finding and stopped are told apart`() {
        assertEquals(NowState.Playing, (UiFixtures.playing().toHomeStage() as HomeStage.Listening).now)
        val finding = UiFixtures.playing().copy(status = PlayerStatus.BUFFERING, isPlaying = false)
        assertEquals(NowState.Finding, (finding.toHomeStage() as HomeStage.Listening).now)
        val stopped = UiFixtures.paused().copy(status = PlayerStatus.IDLE, problem = problem(nightBus, 1, stopped = true))
        assertEquals(NowState.Stopped, (stopped.toHomeStage() as HomeStage.Listening).now)
        val ended = UiFixtures.paused().copy(status = PlayerStatus.ENDED)
        assertEquals(NowState.Paused(Duration.ZERO), (ended.toHomeStage() as HomeStage.Listening).now)
    }

    @Test
    fun `up next shows at most three covers in queue order and counts the rest`() {
        val state = UiFixtures.paused(nightBus, hollow, undertow, rosewater, rain, index = 0)
        val next = (state.toHomeStage() as HomeStage.Listening).next as HomeNext.InOrder
        assertEquals(listOf("Hollow", "Undertow", "Rosewater"), next.covers.map { it.title })
        assertEquals(3, next.more)
    }

    @Test
    fun `the last song has nothing next, unless the queue repeats`() {
        val last = UiFixtures.paused(nightBus, hollow, undertow, index = 2)
        assertNull((last.toHomeStage() as HomeStage.Listening).next)
        val repeating = last.copy(repeatMode = RepeatMode.ALL)
        val next = (repeating.toHomeStage() as HomeStage.Listening).next as HomeNext.InOrder
        assertEquals(listOf("Night Bus Home", "Hollow"), next.covers.map { it.title })
        assertEquals(1, next.more)
    }

    @Test
    fun `while shuffled no order is claimed, only how many songs there are`() {
        val state = UiFixtures.paused(nightBus, hollow, undertow, rosewater, rain, index = 1).copy(shuffleEnabled = true)
        val next = (state.toHomeStage() as HomeStage.Listening).next as HomeNext.Shuffled
        assertEquals(5, next.songs)
        assertEquals(listOf("Night Bus Home", "Undertow", "Rosewater"), next.covers.map { it.title })
        val alone = UiFixtures.paused(nightBus).copy(shuffleEnabled = true)
        assertNull((alone.toHomeStage() as HomeStage.Listening).next)
    }

    @Test
    fun `an empty first answer waits half a second before saying nothing is queued`() = runTest {
        val state = MutableStateFlow(PlaybackState())
        val seen = mutableListOf<HomeStage>()
        backgroundScope.launch { state.homeStages().collect { seen += it } }
        runCurrent()
        assertEquals(listOf(HomeStage.Loading), seen)
        state.value = UiFixtures.nothingQueued()
        runCurrent()
        advanceTimeBy(400.milliseconds)
        assertEquals(listOf(HomeStage.Loading), seen)
        state.value = UiFixtures.paused()
        runCurrent()
        assertEquals(HomeStage.Loading, seen.first())
        assertEquals(SongId("bus"), (seen.last() as HomeStage.Listening).song.id)
        // Once something has been shown, an empty queue (cleared) is said at once.
        state.value = UiFixtures.nothingQueued()
        runCurrent()
        assertEquals(HomeStage.Empty, seen.last())
    }

    @Test
    fun `nothing queued is said after the wait`() = runTest {
        val state = MutableStateFlow(UiFixtures.nothingQueued())
        val seen = mutableListOf<HomeStage>()
        backgroundScope.launch { state.homeStages().collect { seen += it } }
        runCurrent()
        advanceTimeBy(501.milliseconds)
        runCurrent()
        assertEquals(listOf(HomeStage.Loading, HomeStage.Empty), seen)
    }

    @Test
    fun `playback that can't be reached shows the first visit after three seconds`() = runTest {
        val state = MutableStateFlow(PlaybackState(connection = ConnectionStatus.CONNECTING))
        val seen = mutableListOf<HomeStage>()
        backgroundScope.launch { state.homeStages().collect { seen += it } }
        runCurrent()
        advanceTimeBy(2.9.seconds)
        assertEquals(listOf(HomeStage.Loading), seen)
        advanceTimeBy(0.2.seconds)
        runCurrent()
        assertEquals(listOf(HomeStage.Loading, HomeStage.Empty), seen)
    }

    @Test
    fun `when playback goes away the last song stays, paused`() = runTest {
        val state = MutableStateFlow(UiFixtures.playing())
        val seen = mutableListOf<HomeStage>()
        backgroundScope.launch { state.homeStages().collect { seen += it } }
        runCurrent()
        state.value = PlaybackState(connection = ConnectionStatus.DISCONNECTED)
        runCurrent()
        val kept = seen.last() as HomeStage.Listening
        assertEquals(SongId("bus"), kept.song.id)
        assertEquals(NowState.Paused(Duration.ZERO), kept.now)
    }
}
