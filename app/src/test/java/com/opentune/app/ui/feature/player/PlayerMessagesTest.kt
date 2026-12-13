package com.opentune.app.ui.feature.player

import app.cash.turbine.test
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.hollow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerMessagesTest {

    private val playing = UiFixtures.playing()
    private val state = MutableStateFlow(playing)

    @Test
    fun `a skipped song is named`() = runTest {
        state.problemMessages().test {
            state.value = playing.copy(problem = UiFixtures.problem(hollow, 1, stopped = false))
            assertEquals(PlayerMessage.Skipped("Hollow"), awaitItem())
        }
    }

    @Test
    fun `a song that stopped playback is named`() = runTest {
        state.problemMessages().test {
            state.value = playing.copy(problem = UiFixtures.problem(hollow, 1, stopped = true))
            assertEquals(PlayerMessage.Stopped("Hollow"), awaitItem())
        }
    }

    @Test
    fun `a problem is told once, however often the player reports it`() = runTest {
        state.problemMessages().test {
            val problem = UiFixtures.problem(hollow, 1, stopped = false)
            state.value = playing.copy(problem = problem)
            awaitItem()
            state.value = UiFixtures.paused().copy(problem = problem)
            expectNoEvents()
        }
    }

    @Test
    fun `the same problem happening again is told again`() = runTest {
        state.problemMessages().test {
            state.value = playing.copy(problem = UiFixtures.problem(hollow, 1, stopped = false))
            awaitItem()
            state.value = playing.copy(problem = UiFixtures.problem(hollow, 2, stopped = false))
            assertEquals(PlayerMessage.Skipped("Hollow"), awaitItem())
        }
    }

    @Test
    fun `a problem from before the app was opened is not told`() = runTest {
        state.value = playing.copy(problem = UiFixtures.problem(hollow, 7, stopped = true))
        state.problemMessages().test {
            state.value = UiFixtures.paused().copy(problem = UiFixtures.problem(hollow, 7, stopped = true))
            expectNoEvents()
        }
    }

    @Test
    fun `a song no longer queued has no name`() = runTest {
        state.problemMessages().test {
            state.value = PlaybackState(problem = UiFixtures.problem(hollow, 1, stopped = false))
            assertEquals(PlayerMessage.Skipped(null), awaitItem())
        }
    }
}
