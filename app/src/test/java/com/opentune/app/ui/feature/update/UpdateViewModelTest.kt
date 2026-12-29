package com.opentune.app.ui.feature.update

import com.opentune.app.domain.model.AppUpdate
import com.opentune.app.domain.model.UpdateProblem
import com.opentune.app.domain.model.UpdateStage
import com.opentune.app.domain.model.UpdateState
import com.opentune.app.testing.FakeAppUpdates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val updates = FakeAppUpdates()
    private val known = UpdateState(update = AppUpdate("1.2", emptyList(), 1))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `it looks a moment after opening and brings the card up`() = runTest(dispatcher) {
        updates.tells = true
        val model = UpdateViewModel(updates)
        val looking = launch { model.keepLooking() }
        assertFalse(model.isOpen.value)
        advanceTimeBy(4_000)
        assertTrue(model.isOpen.value)
        assertEquals(listOf(false), updates.checks)
        looking.cancel()
    }

    @Test
    fun `putting it away is remembered, except while it downloads`() = runTest(dispatcher) {
        val model = UpdateViewModel(updates)
        updates.state.value = known
        model.lookNow()
        assertTrue(model.isOpen.value)
        model.dismiss()
        assertFalse(model.isOpen.value)
        assertEquals(1, updates.laters)
        updates.state.value = known.copy(stage = UpdateStage.Downloading(0.1f))
        model.dismiss()
        assertEquals(1, updates.laters)
    }

    @Test
    fun `a download that ends while hidden brings the card back, and Android isn't asked by itself`() = runTest(dispatcher) {
        val model = UpdateViewModel(updates)
        model.download()
        updates.state.value = known.copy(stage = UpdateStage.Downloading(0.1f))
        model.dismiss()
        updates.state.value = known.copy(stage = UpdateStage.Ready)
        assertTrue(model.isOpen.value)
        assertFalse(model.takeInstallWish())
    }

    @Test
    fun `leave given in Android's settings goes straight on, once`() = runTest(dispatcher) {
        val model = UpdateViewModel(updates)
        updates.allowed = false
        model.install()
        model.cameBack()
        assertEquals("still not allowed", 1, updates.installs)
        model.install()
        updates.allowed = true
        model.cameBack()
        model.cameBack()
        assertEquals(3, updates.installs)
    }

    @Test
    fun `Update leads on to Android once`() = runTest(dispatcher) {
        val model = UpdateViewModel(updates)
        model.download()
        assertEquals(1, updates.downloads)
        assertTrue(model.takeInstallWish())
        assertFalse(model.takeInstallWish())
        updates.state.value = known.copy(stage = UpdateStage.Failed(UpdateProblem.CONNECTION))
        model.lookNow()
        assertTrue(updates.checks.isEmpty())
    }
}
