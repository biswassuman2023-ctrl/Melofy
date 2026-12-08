package com.opentune.app.domain.repository

import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import kotlinx.coroutines.flow.Flow

/**
 * Persists user choices about providers (enabled state, priority).
 * Providers without a saved entry use the registry's defaults.
 */
interface ProviderSettingsRepository {
    /** Saved settings, keyed by provider. Emits again whenever they change. */
    val settings: Flow<Map<ProviderId, ProviderSetting>>

    suspend fun save(id: ProviderId, setting: ProviderSetting)
}
