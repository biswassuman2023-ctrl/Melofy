package com.opentune.app.data.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreProviderSettingsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val alpha = ProviderId("alpha")
    private val beta = ProviderId("beta-radio")

    @Test
    fun `empty store has no settings`() = runTest {
        assertTrue(repository(file()).settings.first().isEmpty())
    }

    @Test
    fun `saved settings are read back and overwritten`() = runTest {
        val repository = repository(file())

        repository.save(alpha, ProviderSetting(enabled = false, priority = 5))
        repository.save(beta, ProviderSetting(enabled = true, priority = 1))
        repository.save(alpha, ProviderSetting(enabled = true, priority = 7))

        assertEquals(
            mapOf(
                alpha to ProviderSetting(enabled = true, priority = 7),
                beta to ProviderSetting(enabled = true, priority = 1),
            ),
            repository.settings.first(),
        )
    }

    @Test
    fun `unrelated and malformed keys are ignored`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { file() }
        dataStore.edit {
            it[stringPreferencesKey("theme")] = "dark"
            it[stringPreferencesKey("provider.Bad Id.enabled")] = "x"
        }
        val repository = DataStoreProviderSettingsRepository(dataStore)
        repository.save(alpha, ProviderSetting(enabled = true, priority = 3))

        assertEquals(mapOf(alpha to ProviderSetting(true, 3)), repository.settings.first())
    }

    @Test
    fun `settings persist across store instances`() = runTest {
        val file = file()
        val firstScope = storeScope()
        DataStoreProviderSettingsRepository(PreferenceDataStoreFactory.create(scope = firstScope) { file })
            .save(alpha, ProviderSetting(enabled = false, priority = 2))
        firstScope.cancel()

        val reopened = DataStoreProviderSettingsRepository(
            PreferenceDataStoreFactory.create(scope = storeScope()) { file },
        )

        assertEquals(mapOf(alpha to ProviderSetting(false, 2)), reopened.settings.first())
    }

    private fun TestScope.repository(file: File) =
        DataStoreProviderSettingsRepository(PreferenceDataStoreFactory.create(scope = backgroundScope) { file })

    private fun TestScope.storeScope() = CoroutineScope(Job() + UnconfinedTestDispatcher(testScheduler))

    private fun file() = File(tmp.root, "settings-${System.nanoTime()}.preferences_pb")
}
