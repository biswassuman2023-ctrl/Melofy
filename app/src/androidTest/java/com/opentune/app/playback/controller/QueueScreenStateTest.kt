package com.opentune.app.playback.controller

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.sound.PlaybackSound
import com.opentune.app.playback.sound.SleepTimer
import com.opentune.app.testing.FakeAudioOutput
import com.opentune.app.ui.feature.player.PlayerViewModel
import com.opentune.app.ui.feature.queue.QueueUiState
import com.opentune.app.ui.feature.queue.moveWithin
import com.opentune.app.ui.light.CoverLightSource
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Every edit from the queue sheet, against the real service: afterwards the sheet shows what playback holds. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class QueueScreenStateTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream

    private lateinit var rig: QueueRig
    private lateinit var viewModel: PlayerViewModel
    private val screen = CoroutineScope(Dispatchers.Main)
    private val sheet: QueueUiState get() = viewModel.queue.value

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream).also { it.start() }
        onMain { viewModel = PlayerViewModel(controller, CoverLightSource { null }, FakeAudioOutput(), PlaybackSound(SleepTimer())) }
        screen.launch { viewModel.ui.collect { } }
        screen.launch { viewModel.queue.collect { } }
    }

    @After
    fun tearDown() {
        screen.cancel()
        rig.stop()
    }

    @Test
    fun theSheetMatchesPlaybackAfterEveryEdit() {
        rig.ok { play(rig.songs("a", "b", "c", "d", "e"), startIndex = 1) }
        rig.awaitPlaying("b")
        matches("start")

        // Move d to the top of the songs to come.
        onMain { viewModel.moveInQueue(move("d", to = 0), song("d")) }
        rig.await("d after b") { ids(it) == listOf("a", "b", "d", "c", "e") }
        matches("after the move")

        // Play next an earlier song.
        onMain { viewModel.playNextFromQueue(song("a")) }
        rig.await("a after b") { ids(it) == listOf("b", "a", "d", "c", "e") }
        matches("after play next")

        // Take c out: playback keeps it until the removal is completed.
        onMain { viewModel.removeFromQueue(song("c")) }
        rig.awaitTrue("c gone from the sheet") { sheet.upcoming.none { it.id.value == "c" } }
        rig.assertQueue("b", "a", "d", "c", "e", current = "b")
        onMain { viewModel.commitRemoval() }
        rig.await("c removed") { ids(it) == listOf("b", "a", "d", "e") }
        matches("after the removal")

        // Undo leaves playback untouched.
        onMain {
            val e = song("e")
            viewModel.removeFromQueue(e)
            viewModel.undoRemoval(e)
        }
        rig.awaitTrue("e back on the sheet") { sheet.upcoming.any { it.id.value == "e" } }
        rig.assertQueue("b", "a", "d", "e", current = "b")

        // Play a song from the sheet.
        onMain { viewModel.playFromQueue(song("d")) }
        rig.awaitPlaying("d")
        matches("after playing d")
    }

    @Test
    fun aRemovedSongIsTakenOutAsPlaybackReachesIt() {
        rig.ok { play(rig.songs("a", "b", "c"), startIndex = 0) }
        rig.awaitPlaying("a")
        onMain { viewModel.removeFromQueue(song("b")) }
        rig.awaitTrue("b gone from the sheet") { sheet.upcoming.none { it.id.value == "b" } }
        onMain { viewModel.next() }
        rig.await("b removed and c current") { ids(it) == listOf("a", "c") && it.currentEntry?.songId?.value == "c" }
        rig.awaitPlaying("c")
        matches("after skipping over the removed song")
    }

    private fun ids(state: PlaybackState) = state.queue.map { it.songId.value }

    private fun song(id: String) = (sheet.earlier + sheet.upcoming + listOfNotNull(sheet.current)).first { it.id.value == id }

    private fun move(id: String, to: Int) = requireNotNull(
        moveWithin(
            queue = sheet.earlier.map { it.id } + listOfNotNull(sheet.current?.id) + sheet.upcoming.map { it.id },
            region = sheet.upcoming.map { it.id },
            regionStartsAfter = sheet.current?.id,
            song = SongId(id),
            to = to,
        ),
    )

    /** The sheet holds playback's songs in playback's order, round playback's current song. */
    private fun matches(what: String) {
        rig.awaitTrue("the sheet matches playback $what: sheet $sheet, playback ${ids(rig.state)}", timeoutMs = 10_000) {
            val state = rig.state
            val shown = sheet.earlier.map { it.id.value } + listOfNotNull(sheet.current?.id?.value) + sheet.upcoming.map { it.id.value }
            shown == ids(state) && sheet.current?.id == state.currentEntry?.songId
        }
    }

    private fun onMain(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)
}
