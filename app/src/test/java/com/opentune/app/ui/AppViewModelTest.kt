package com.opentune.app.ui

import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val saved = MutableSharedFlow<Appearance>(replay = 1)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the look is unknown until it has been read and then follows changes`() = runTest(dispatcher) {
        val viewModel = AppViewModel(FakeAppearanceRepository(saved))
        runCurrent()
        assertNull(viewModel.appearance.value)

        saved.emit(Appearance())
        runCurrent()
        assertEquals(Appearance(), viewModel.appearance.value)

        saved.emit(Appearance(theme = ThemeChoice.DARK))
        runCurrent()
        assertEquals(ThemeChoice.DARK, viewModel.appearance.value?.theme)
    }

    private class FakeAppearanceRepository(override val appearance: Flow<Appearance>) : AppearanceRepository {
        override suspend fun setTheme(theme: ThemeChoice) = Unit
        override suspend fun setSolidPanels(enabled: Boolean) = Unit
        override suspend fun setLessMotion(enabled: Boolean) = Unit
    }
}
