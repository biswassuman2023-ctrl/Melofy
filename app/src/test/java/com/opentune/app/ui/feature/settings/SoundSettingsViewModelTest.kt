package com.opentune.app.ui.feature.settings

import android.content.Intent
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.playback.sound.DeviceEqualizer
import com.opentune.app.testing.InMemoryMusicSources
import com.opentune.app.testing.InMemoryPlaybackSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SoundSettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val settings = InMemoryPlaybackSettings()
    private val sources = InMemoryMusicSources(InMemoryMusicSources.youTube())
    private val viewModel by lazy { SoundSettingsViewModel(settings, sources, NoEqualizer) }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `each choice is saved and shown`() = watching {
        assertEquals(PlaybackSettings(), viewModel.ui.value.settings)
        viewModel.setWifiQuality(QualityChoice.AUTOMATIC)
        viewModel.setMobileQuality(QualityChoice.LOW)
        viewModel.setSkipSilence(true)
        runCurrent()
        assertEquals(PlaybackSettings(QualityChoice.AUTOMATIC, QualityChoice.LOW, skipSilence = true), viewModel.ui.value.settings)
    }

    @Test
    fun `float output and skipping silence turn each other off`() = watching {
        viewModel.setSkipSilence(true)
        viewModel.setOutput(OutputFormat.FLOAT_32)
        runCurrent()
        assertEquals(PlaybackSettings(output = OutputFormat.FLOAT_32), viewModel.ui.value.settings)
        viewModel.setSkipSilence(true)
        runCurrent()
        assertEquals(PlaybackSettings(skipSilence = true), viewModel.ui.value.settings)
    }

    @Test
    fun `choosing lossless says so when no source used for playing has it`() = watching {
        assertFalse(viewModel.ui.value.losslessMissing)
        viewModel.setWifiQuality(QualityChoice.LOSSLESS)
        runCurrent()
        assertTrue(viewModel.ui.value.losslessMissing)

        sources.sources.update { all -> all.map { it.copy(lossless = true) } }
        runCurrent()
        assertFalse(viewModel.ui.value.losslessMissing)

        sources.setUsedForPlaying(sources.sources.value.single().id, false)
        runCurrent()
        assertTrue(viewModel.ui.value.losslessMissing)
    }

    private fun watching(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        backgroundScope.launch { viewModel.ui.collect {} }
        runCurrent()
        test()
    }

    private object NoEqualizer : DeviceEqualizer {
        override fun panel(): Intent? = null
        override fun open(audioSession: Int) = Unit
        override fun close(audioSession: Int) = Unit
    }
}
