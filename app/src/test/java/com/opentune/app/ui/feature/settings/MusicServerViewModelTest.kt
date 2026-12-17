package com.opentune.app.ui.feature.settings

import com.opentune.app.domain.model.ConnectProblem
import com.opentune.app.testing.InMemoryMusicServer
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

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a failed sign-in says why until the next try, and a good one connects`() = runTest(dispatcher) {
        val viewModel = MusicServerViewModel(servers)
        backgroundScope.launch { viewModel.ui.collect { } }
        assertFalse("nothing is shown before it is known", viewModel.ui.value.known)
        servers.problem = ConnectProblem.WRONG_SIGN_IN
        viewModel.connect("music.test", "sam", "wrong")
        runCurrent()
        assertEquals(MusicServerUiState(known = true, problem = ConnectProblem.WRONG_SIGN_IN), viewModel.ui.value)
        servers.problem = null
        viewModel.connect("music.test", "sam", "sesame")
        runCurrent()
        assertEquals("sam", viewModel.ui.value.server?.username)
        assertNull(viewModel.ui.value.problem)
        viewModel.disconnect()
        runCurrent()
        assertNull(viewModel.ui.value.server)
    }
}
