package com.opentune.app.ui.feature.player

import app.cash.turbine.test
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SongId
import com.opentune.app.ui.feature.queue.QueueStatus
import com.opentune.app.ui.feature.queue.moveWithin
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.playback.output.OutputDevice
import com.opentune.app.playback.output.OutputKind
import com.opentune.app.playback.sound.PlaybackSound
import com.opentune.app.playback.sound.SleepTimer
import com.opentune.app.testing.FakeAudioOutput
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.hollow
import com.opentune.app.testing.UiFixtures.nightBus
import com.opentune.app.ui.light.CoverLightSource
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val player = FakePlaybackController()
    private val askedCovers = mutableListOf<String>()
    private val output = FakeAudioOutput()
    private val viewModel by lazy {
        PlayerViewModel(player, CoverLightSource { askedCovers += it; null }, output, PlaybackSound(SleepTimer { 0.seconds }))
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `nothing queued shows no song`() = watching {
        player.state.value = UiFixtures.nothingQueued()
        runCurrent()
        assertNull(ui.song)
    }

    @Test
    fun `the current song is shown`() = watching {
        player.state.value = UiFixtures.playing(index = 1)
        runCurrent()
        assertEquals("Hollow", ui.song?.title)
        assertEquals("Idris", ui.song?.artist)
    }

    @Test
    fun `a moving position changes the progress and nothing else`() = runTest(dispatcher) {
        player.state.value = UiFixtures.playing()
        backgroundScope.launch { viewModel.progress.collect { } }
        viewModel.ui.test {
            runCurrent()
            assertEquals("Night Bus Home", expectMostRecentItem().song?.title)
            player.state.value = UiFixtures.playing().copy(position = 2.minutes)
            runCurrent()
            assertEquals(0.5f, viewModel.progress.value.fraction, 0.001f)
            expectNoEvents()
        }
    }

    @Test
    fun `what the player is doing`() = watching {
        val state = UiFixtures.playing()
        assertActivity(PlayerActivity.PLAYING, state)
        assertActivity(PlayerActivity.PAUSED, UiFixtures.paused())
        assertActivity(PlayerActivity.WAITING, state.copy(status = PlayerStatus.BUFFERING, isPlaying = false))
        assertActivity(PlayerActivity.PAUSED, UiFixtures.paused().copy(status = PlayerStatus.BUFFERING))
        assertActivity(PlayerActivity.PAUSED, state.copy(status = PlayerStatus.ENDED, isPlaying = false))
        assertActivity(PlayerActivity.PAUSED, UiFixtures.paused().copy(status = PlayerStatus.IDLE))
        // Another app has the sound for a moment: pressing the button would still pause.
        assertActivity(PlayerActivity.PLAYING, state.copy(isPlaying = false))
    }

    @Test
    fun `a song that a problem stopped can be tried again, but a skipped one leaves no trace`() = watching {
        val idle = UiFixtures.playing().copy(status = PlayerStatus.IDLE, isPlaying = false)
        assertActivity(PlayerActivity.STOPPED, idle.copy(problem = UiFixtures.problem(nightBus, 1, stopped = true)))
        assertActivity(PlayerActivity.PAUSED, idle.copy(problem = UiFixtures.problem(hollow, 1, stopped = true)))
        assertActivity(PlayerActivity.PLAYING, UiFixtures.playing().copy(problem = UiFixtures.problem(hollow, 1, stopped = false)))
    }

    @Test
    fun `next is off only on the last song with shuffle and repeat off`() = watching {
        assertTrue(shown(UiFixtures.playing(index = 0)).canSkipNext)
        val last = UiFixtures.playing(index = 1)
        assertFalse(shown(last).canSkipNext)
        assertTrue(shown(last.copy(shuffleEnabled = true)).canSkipNext)
        assertTrue(shown(last.copy(repeatMode = RepeatMode.ALL)).canSkipNext)
    }

    @Test
    fun `the song stays while the app is connecting to the player again`() = runTest(dispatcher) {
        player.state.value = UiFixtures.playing()
        val first = backgroundScope.launch { viewModel.ui.collect { } }
        runCurrent()
        first.cancel()
        testScheduler.advanceTimeBy(6_000)
        player.state.value = PlaybackState()
        viewModel.ui.test {
            assertEquals("Night Bus Home", awaitItem().song?.title)
            player.state.value = PlaybackState(connection = ConnectionStatus.CONNECTING)
            runCurrent()
            expectNoEvents()
            player.state.value = UiFixtures.playing(index = 1)
            assertEquals("Hollow", awaitItem().song?.title)
        }
    }

    @Test
    fun `when the player goes away its song stays, paused`() = watching {
        assertActivity(PlayerActivity.PLAYING, UiFixtures.playing())
        assertActivity(PlayerActivity.PAUSED, PlaybackState())
        assertEquals("Night Bus Home", ui.song?.title)
    }

    @Test
    fun `the buttons reach the player`() = runTest(dispatcher) {
        viewModel.togglePlay()
        viewModel.next()
        runCurrent()
        assertEquals(listOf("playPause", "skipToNext"), player.commands)
    }

    @Test
    fun `the first song's cover is asked for at once`() = runTest(dispatcher) {
        backgroundScope.launch { viewModel.light.collect { } }
        runCurrent()
        player.state.value = UiFixtures.playing(UiFixtures.entry("a", "A", null, cover = "cover"))
        runCurrent()
        assertEquals(listOf("cover"), askedCovers)
    }

    @Test
    fun `repeat one doesn't light next on the last song`() = watching {
        assertFalse(shown(UiFixtures.playing(index = 1).copy(repeatMode = RepeatMode.ONE)).canSkipNext)
    }

    @Test
    fun `every player control reaches the player`() = watching {
        shown(UiFixtures.playing().copy(shuffleEnabled = true))
        viewModel.previous()
        viewModel.seekTo(95.seconds)
        viewModel.toggleShuffle()
        viewModel.cycleRepeat()
        viewModel.clearQueue()
        runCurrent()
        assertEquals(
            listOf("skipToPrevious", "seekTo 1m 35s", "setShuffle false", "cycleRepeat", "clearQueue"),
            player.commands,
        )
    }

    @Test
    fun `shuffle and repeat are shown as they are`() = watching {
        val shownState = shown(UiFixtures.playing().copy(shuffleEnabled = true, repeatMode = RepeatMode.ONE))
        assertTrue(shownState.shuffle)
        assertEquals(RepeatMode.ONE, shownState.repeat)
    }

    @Test
    fun `the next song is named only when it is known`() = watching {
        assertEquals(UpNext.Next("Hollow", "Idris", null), shown(UiFixtures.playing(index = 0)).upNext)
        assertEquals(UpNext.LastSong, shown(UiFixtures.playing(index = 1)).upNext)
        assertEquals(UpNext.LastSong, shown(UiFixtures.playing(index = 1).copy(repeatMode = RepeatMode.ONE)).upNext)
        assertEquals(
            UpNext.Next("Night Bus Home", "Low Signal", null),
            shown(UiFixtures.playing(index = 1).copy(repeatMode = RepeatMode.ALL)).upNext,
        )
        // While shuffled, Melofy doesn't know which song is next, so it doesn't guess.
        assertEquals(UpNext.Shuffled(2), shown(UiFixtures.playing(index = 0).copy(shuffleEnabled = true)).upNext)
    }

    @Test
    fun `song details come from the queue`() = watching {
        val song = UiFixtures.entry("a", "A", "B").copy(album = "C", duration = 3.minutes)
        val shownSong = shown(UiFixtures.playing(song)).song
        assertEquals("C", shownSong?.album)
        assertEquals(3.minutes, shownSong?.duration)
    }

    @Test
    fun `a picker that won't open is explained, and the device is read again`() = runTest(dispatcher) {
        viewModel.messages.test {
            viewModel.openOutputPicker()
            expectNoEvents()
            output.pickerOpens = false
            viewModel.openOutputPicker()
            assertEquals(PlayerMessage.NoOutputPicker, awaitItem())
        }
        assertEquals(2, output.pickersOpened)
        assertEquals(2, output.refreshes)
    }

    @Test
    fun `the output device is the one android reports`() = runTest(dispatcher) {
        assertNull(viewModel.outputDevice.value)
        output.device.value = OutputDevice(OutputKind.BLUETOOTH, "Pixel Buds")
        assertEquals("Pixel Buds", viewModel.outputDevice.value?.name)
    }

    @Test
    fun `the queue sheet shows playback's queue`() = queueWatching {
        player.state.value = UiFixtures.playing(nightBus, hollow, third)
        runCurrent()
        assertEquals(nightBus.songId, queue.current?.id)
        assertEquals(listOf(hollow.songId, third.songId), queue.upcoming.map { it.id })
    }

    @Test
    fun `queue edits name songs, never places`() = queueWatching {
        player.state.value = UiFixtures.playing(nightBus, hollow, third)
        runCurrent()
        val hollowSong = queue.upcoming.first()
        val thirdSong = queue.upcoming.last()
        viewModel.playFromQueue(thirdSong)
        viewModel.playNextFromQueue(thirdSong)
        viewModel.moveInQueue(moveWithin(ids(), listOf(hollow.songId, third.songId), nightBus.songId, hollow.songId, 1)!!, hollowSong)
        runCurrent()
        assertEquals(
            listOf("skipToQueueItem third", "move third after bus", "move hollow after third"),
            player.commands,
        )
    }

    @Test
    fun `once playback has answered a move, the sheet shows playback's order`() = queueWatching {
        player.state.value = UiFixtures.playing(nightBus, hollow, third)
        runCurrent()
        val hollowSong = queue.upcoming.first()
        viewModel.moveInQueue(moveWithin(ids(), listOf(hollow.songId, third.songId), nightBus.songId, hollow.songId, 1)!!, hollowSong)
        runCurrent()
        // The fake doesn't change its queue: once it has answered, the sheet shows playback's order.
        assertEquals(listOf(hollow.songId, third.songId), queue.upcoming.map { it.id })
    }

    @Test
    fun `a removed song leaves the screen at once and playback only when it is completed`() = queueWatching {
        player.state.value = UiFixtures.playing(nightBus, hollow, third)
        runCurrent()
        val hollowSong = queue.upcoming.first()
        viewModel.removeFromQueue(hollowSong)
        runCurrent()
        assertEquals(listOf(third.songId), queue.upcoming.map { it.id })
        assertEquals(hollowSong, viewModel.removal.value)
        assertEquals("Song third", (ui.upNext as UpNext.Next).title)
        assertTrue(player.commands.isEmpty())

        viewModel.commitRemoval()
        runCurrent()
        assertEquals(listOf("remove hollow"), player.commands)
        assertNull(viewModel.removal.value)
    }

    @Test
    fun `undo puts the song back and playback never hears of it`() = queueWatching {
        player.state.value = UiFixtures.playing(nightBus, hollow, third)
        runCurrent()
        val hollowSong = queue.upcoming.first()
        viewModel.removeFromQueue(hollowSong)
        viewModel.undoRemoval(hollowSong)
        viewModel.commitRemoval()
        runCurrent()
        assertEquals(listOf(hollow.songId, third.songId), queue.upcoming.map { it.id })
        assertTrue(player.commands.isEmpty())
    }

    @Test
    fun `a second removal completes the first`() = queueWatching {
        player.state.value = UiFixtures.playing(nightBus, hollow, third)
        runCurrent()
        val (hollowSong, thirdSong) = queue.upcoming
        viewModel.removeFromQueue(hollowSong)
        viewModel.removeFromQueue(thirdSong)
        runCurrent()
        assertEquals(listOf("remove hollow"), player.commands)
        assertEquals(thirdSong, viewModel.removal.value)
    }

    @Test
    fun `a removed song that comes to play is removed before it can`() = queueWatching {
        player.state.value = UiFixtures.playing(nightBus, hollow, third)
        runCurrent()
        viewModel.removeFromQueue(queue.upcoming.first())
        player.state.value = UiFixtures.playing(nightBus, hollow, third, index = 1)
        runCurrent()
        assertEquals(listOf("remove hollow"), player.commands)
    }

    @Test
    fun `a refused edit is told and the queue is playback's again`() = queueWatching {
        player.state.value = UiFixtures.playing(nightBus, hollow, third)
        runCurrent()
        player.answer = AppResult.Failure(AppError.Unexpected("no"))
        viewModel.messages.test {
            viewModel.playFromQueue(queue.upcoming.last())
            runCurrent()
            assertEquals(PlayerMessage.QueueEditFailed(QueueEdit.PLAY, "Song third"), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `removing a song that has already gone says nothing`() = queueWatching {
        player.state.value = UiFixtures.playing(nightBus, hollow, third)
        runCurrent()
        player.answer = AppResult.Failure(AppError.NotFound)
        viewModel.messages.test {
            viewModel.removeFromQueue(queue.upcoming.first())
            viewModel.commitRemoval()
            runCurrent()
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `while reconnecting the sheet keeps the last queue and says so`() = queueWatching {
        player.state.value = UiFixtures.playing(nightBus, hollow, third)
        runCurrent()
        player.state.value = PlaybackState(connection = ConnectionStatus.CONNECTING)
        runCurrent()
        assertEquals(QueueStatus.CONNECTING, queue.status)
        assertEquals(nightBus.songId, queue.current?.id)
    }

    private val third = UiFixtures.entry("third", "Song third", "Artist")
    private val queue get() = viewModel.queue.value
    private fun ids(): List<SongId> = listOf(nightBus.songId, hollow.songId, third.songId)

    private fun queueWatching(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        backgroundScope.launch { viewModel.ui.collect { } }
        backgroundScope.launch { viewModel.queue.collect { } }
        runCurrent()
        test()
    }

    private val ui get() = viewModel.ui.value

    private fun watching(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        backgroundScope.launch { viewModel.ui.collect { } }
        runCurrent()
        test()
    }

    private fun TestScope.shown(state: PlaybackState): PlayerUiState {
        player.state.value = state
        runCurrent()
        return ui
    }

    private fun TestScope.assertActivity(expected: PlayerActivity, state: PlaybackState) =
        assertEquals(expected, shown(state).activity)
}
