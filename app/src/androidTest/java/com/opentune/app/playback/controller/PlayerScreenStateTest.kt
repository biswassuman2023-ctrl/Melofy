package com.opentune.app.playback.controller

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.sound.PlaybackSound
import com.opentune.app.playback.sound.SleepTimer
import com.opentune.app.testing.FakeAudioOutput
import com.opentune.app.ui.feature.player.PlayerActivity
import com.opentune.app.ui.feature.player.PlayerMessage
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.feature.player.PlayerViewModel
import com.opentune.app.ui.light.CoverLightSource
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.CopyOnWriteArrayList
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

/** What the screens are told while the real service plays generated tones. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlayerScreenStateTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream

    private lateinit var rig: QueueRig
    private lateinit var viewModel: PlayerViewModel
    private val screen = CoroutineScope(Dispatchers.Main)
    private val messages = CopyOnWriteArrayList<PlayerMessage>()
    private val ui: PlayerUiState get() = viewModel.ui.value

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream).also { it.start() }
        onMain { viewModel = PlayerViewModel(controller, CoverLightSource { null }, FakeAudioOutput(), PlaybackSound(SleepTimer())) }
        screen.launch { viewModel.ui.collect { } }
        screen.launch { viewModel.progress.collect { } }
        screen.launch { viewModel.messages.collect { messages += it } }
    }

    @After
    fun tearDown() {
        screen.cancel()
        rig.stop()
    }

    @Test
    fun theDockFollowsTheSongAndItsButtonsWork() {
        rig.ok { play(rig.songs("a", "b"), startIndex = 0) }
        shows("a playing") { it.song?.title == "Song a" && it.activity == PlayerActivity.PLAYING && it.canSkipNext }
        rig.awaitTrue("progress moves") { viewModel.progress.value.fraction > 0f }

        onMain { viewModel.togglePlay() }
        shows("a paused") { it.activity == PlayerActivity.PAUSED }

        onMain { viewModel.togglePlay() }
        shows("a playing again") { it.activity == PlayerActivity.PLAYING }

        onMain { viewModel.next() }
        shows("b playing") { it.song?.title == "Song b" && it.activity == PlayerActivity.PLAYING && !it.canSkipNext }

        rig.ok { clearQueue() }
        shows("nothing") { it.song == null }
    }

    @Test
    fun aSongThatCannotPlayIsSkippedAndNamed() {
        rig.answers["a"] = AppResult.Failure(AppError.NotFound)
        rig.ok { play(rig.songs("a", "b"), startIndex = 0) }
        shows("b playing") { it.song?.title == "Song b" && it.activity == PlayerActivity.PLAYING }
        rig.awaitTrue("one message, got $messages") { messages.toList() == listOf(PlayerMessage.Skipped("Song a")) }
    }

    @Test
    fun withoutAConnectionTheSongWaitsToBeTriedAgain() {
        rig.answers["a"] = AppResult.Failure(AppError.Network)
        rig.ok { play(rig.songs("a", "b"), startIndex = 0) }
        shows("a stopped") { it.song?.title == "Song a" && it.activity == PlayerActivity.STOPPED }
        rig.awaitTrue("one message, got $messages") { messages.toList() == listOf(PlayerMessage.Stopped("Song a")) }

        rig.answers.remove("a")
        onMain { viewModel.togglePlay() }
        shows("a playing") { it.song?.title == "Song a" && it.activity == PlayerActivity.PLAYING }
    }

    private fun shows(what: String, condition: (PlayerUiState) -> Boolean) =
        rig.awaitTrue("the dock shows $what, not $ui", timeoutMs = 15_000) { condition(ui) }

    private fun onMain(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)
}
