package com.opentune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStorePlaybackSettingsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val file by lazy { File(tmp.root, "playback_settings.preferences_pb") }

    @Test
    fun `nothing saved keeps songs as they always sounded`() = runTest {
        val saved = DataStorePlaybackSettingsRepository(store()).settings.first()
        assertEquals(PlaybackSettings(QualityChoice.HIGH, QualityChoice.HIGH, OutputFormat.PCM_16, skipSilence = false), saved)
    }

    @Test
    fun `choices are saved, each leaving the others alone`() = runTest {
        val repository = DataStorePlaybackSettingsRepository(store())
        repository.update { it.copy(wifiQuality = QualityChoice.LOSSLESS) }
        repository.update { it.copy(mobileQuality = QualityChoice.LOW) }
        repository.update { it.withSkipSilence(true) }
        assertEquals(PlaybackSettings(QualityChoice.LOSSLESS, QualityChoice.LOW, OutputFormat.PCM_16, skipSilence = true), repository.settings.first())
    }

    @Test
    fun `float output and skipping silence are never both saved`() = runTest {
        val repository = DataStorePlaybackSettingsRepository(store())
        repository.update { it.withSkipSilence(true) }
        repository.update { it.withOutput(OutputFormat.FLOAT_32) }
        assertEquals(PlaybackSettings(output = OutputFormat.FLOAT_32), repository.settings.first())
        repository.update { it.withSkipSilence(true) }
        assertEquals(PlaybackSettings(skipSilence = true), repository.settings.first())
        assertThrows(IllegalArgumentException::class.java) { PlaybackSettings(output = OutputFormat.FLOAT_32, skipSilence = true) }
    }

    @Test
    fun `unknown words and an impossible pair in the file still give usable settings`() = runTest {
        val store = store()
        store.edit {
            it[stringPreferencesKey("wifi_quality")] = "ULTRA"
            it[stringPreferencesKey("mobile_quality")] = "LOW"
            it[stringPreferencesKey("output_format")] = "FLOAT_32"
            it[booleanPreferencesKey("skip_silence")] = true
        }
        val saved = DataStorePlaybackSettingsRepository(store).settings.first()
        assertEquals(PlaybackSettings(QualityChoice.HIGH, QualityChoice.LOW, OutputFormat.FLOAT_32), saved)
        assertFalse(saved.skipSilence)
    }

    @Test
    fun `a damaged file gives the defaults`() = runTest {
        file.writeBytes(byteArrayOf(0x7F, 0x00, 0x7F, 0x11))
        assertEquals(PlaybackSettings(), DataStorePlaybackSettingsRepository(store()).settings.first())
    }

    private fun TestScope.store(): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }
}
