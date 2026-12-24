package com.opentune.app.ui.feature.settings

import com.opentune.app.domain.model.ConnectProblem
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.testing.InMemoryMusicServer
import com.opentune.app.testing.InMemoryPlaybackSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicServerViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val servers = InMemoryMusicServer()
    private val settings = InMemoryPlaybackSettings()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a failed sign-in says why until the next try, and a good one connects`() = runTest(dispatcher) {
        val viewModel = MusicServerViewModel(servers, settings)
        backgroundScope.launch { viewModel.ui.collect { } }
        assertFalse("nothing is shown before it is known", viewModel.ui.value.known)
        servers.problem = ConnectProblem.WRONG_SIGN_IN
        viewModel.connect("music.test", "sam", "wrong")
        runCurrent()
        assertEquals(MusicServerUiState(known = true, problem = ConnectProblem.WRONG_SIGN_IN, quality = PlaybackSettings()), viewModel.ui.value)
        servers.problem = null
        viewModel.connect("music.test", "sam", "sesame")
        runCurrent()
        assertEquals("sam", viewModel.ui.value.server?.username)
        assertEquals("signing in was an answer", ServerCheck.Answers, viewModel.ui.value.check)
        assertEquals(0, servers.checks)
        assertNull(viewModel.ui.value.problem)
        viewModel.disconnect()
        runCurrent()
        assertNull(viewModel.ui.value.server)
    }

    @Test
    fun `a connected server is asked when its page opens, and again on a press`() = runTest(dispatcher) {
        servers.server.value = MusicServer("https://music.test", "sam")
        servers.problem = ConnectProblem.UNREACHABLE
        val viewModel = MusicServerViewModel(servers, settings)
        backgroundScope.launch { viewModel.ui.collect { } }
        assertEquals("not called connected before it answered", ServerCheck.Asking, viewModel.ui.value.check)
        runCurrent()
        assertEquals(ServerCheck.Fails(ConnectProblem.UNREACHABLE), viewModel.ui.value.check)
        assertEquals("the sign-in stays", "sam", viewModel.ui.value.server?.username)
        servers.problem = null
        viewModel.checkAgain()
        runCurrent()
        assertEquals(ServerCheck.Answers, viewModel.ui.value.check)
        assertEquals(2, servers.checks)
    }

    @Test
    fun `connecting changes no quality, and lossless is chosen for Wi-Fi alone`() = runTest(dispatcher) {
        val viewModel = MusicServerViewModel(servers, settings)
        backgroundScope.launch { viewModel.ui.collect { } }
        viewModel.connect("music.test", "sam", "sesame")
        runCurrent()
        assertEquals(PlaybackSettings(), viewModel.ui.value.quality)
        viewModel.playLosslessOnWifi()
        runCurrent()
        assertEquals(PlaybackSettings(wifiQuality = QualityChoice.LOSSLESS), viewModel.ui.value.quality)
    }
}
