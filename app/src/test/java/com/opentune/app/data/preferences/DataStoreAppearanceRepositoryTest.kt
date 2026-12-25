package com.opentune.app.data.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.SettingsColour
import com.opentune.app.domain.model.ThemeChoice
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreAppearanceRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val file by lazy { File(tmp.root, "appearance.preferences_pb") }

    @Test
    fun `nothing saved gives the defaults`() = runTest {
        assertEquals(Appearance(ThemeChoice.DARK, solidPanels = false, lessMotion = false, SettingsColour.COVER), open().appearance.first())
    }

    @Test
    fun `each choice is saved on its own`() = runTest {
        val repository = open()

        repository.update { it.copy(theme = ThemeChoice.LIGHT) }
        assertEquals(Appearance(theme = ThemeChoice.LIGHT), repository.appearance.first())

        repository.update { it.copy(solidPanels = true) }
        repository.update { it.copy(lessMotion = true) }
        repository.update { it.copy(theme = ThemeChoice.DARK) }
        assertEquals(
            Appearance(ThemeChoice.DARK, solidPanels = true, lessMotion = true),
            repository.appearance.first(),
        )

        repository.update { it.copy(solidPanels = false) }
        assertEquals(Appearance(ThemeChoice.DARK, lessMotion = true), repository.appearance.first())
    }

    @Test
    fun `choices survive a restart`() = runTest {
        val firstRun = storeScope()
        repository(firstRun).update { it.copy(theme = ThemeChoice.DARK) }
        firstRun.cancel()

        assertEquals(Appearance(theme = ThemeChoice.DARK), repository(storeScope()).appearance.first())
    }

    @Test
    fun `an unknown theme is the default one`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }
        dataStore.edit { it[stringPreferencesKey("theme")] = "SEPIA" }

        assertEquals(Appearance(), DataStoreAppearanceRepository(dataStore).appearance.first())
    }

    @Test
    fun `a damaged file gives the defaults`() = runTest {
        file.writeBytes(byteArrayOf(0x7F, 0x00, 0x7F, 0x11))

        assertEquals(Appearance(), open().appearance.first())
    }

    private fun TestScope.open() = repository(backgroundScope)

    private fun repository(scope: CoroutineScope) =
        DataStoreAppearanceRepository(PreferenceDataStoreFactory.create(scope = scope) { file })

    private fun TestScope.storeScope() = CoroutineScope(Job() + UnconfinedTestDispatcher(testScheduler))
}
