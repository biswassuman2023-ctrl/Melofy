package com.opentune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.repository.ProviderSettingsRepository
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The DataStore file that holds provider settings. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ProviderSettingsDataStore

/**
 * Stores each provider's setting as two preference keys:
 * `provider.<id>.enabled` and `provider.<id>.priority`. Both are written together.
 */
class DataStoreProviderSettingsRepository @Inject constructor(
    @param:ProviderSettingsDataStore private val dataStore: DataStore<Preferences>,
) : ProviderSettingsRepository {

    override val settings: Flow<Map<ProviderId, ProviderSetting>> = dataStore.data.map { it.toSettings() }

    override suspend fun save(id: ProviderId, setting: ProviderSetting) {
        dataStore.edit { prefs ->
            prefs[enabledKey(id)] = setting.enabled
            prefs[priorityKey(id)] = setting.priority
        }
    }

    private fun Preferences.toSettings(): Map<ProviderId, ProviderSetting> =
        asMap().keys
            .mapNotNull { key -> providerIdIn(key.name) }
            .distinct()
            .mapNotNull { id ->
                val enabled = this[enabledKey(id)] ?: return@mapNotNull null
                val priority = this[priorityKey(id)] ?: return@mapNotNull null
                id to ProviderSetting(enabled = enabled, priority = priority)
            }
            .toMap()

    /** Extracts the provider id from a key name; ignores keys that are not ours or invalid. */
    private fun providerIdIn(keyName: String): ProviderId? {
        val match = KEY_PATTERN.matchEntire(keyName) ?: return null
        return runCatching { ProviderId(match.groupValues[1]) }.getOrNull()
    }

    private fun enabledKey(id: ProviderId) = booleanPreferencesKey("provider.$id.enabled")

    private fun priorityKey(id: ProviderId) = intPreferencesKey("provider.$id.priority")

    private companion object {
        val KEY_PATTERN = Regex("""provider\.(.+)\.(enabled|priority)""")
    }
}
