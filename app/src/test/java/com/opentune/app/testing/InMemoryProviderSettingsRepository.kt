package com.opentune.app.testing

import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.repository.ProviderSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class InMemoryProviderSettingsRepository(
    initial: Map<ProviderId, ProviderSetting> = emptyMap(),
) : ProviderSettingsRepository {
    private val state = MutableStateFlow(initial)

    override val settings: Flow<Map<ProviderId, ProviderSetting>> = state

    override suspend fun save(id: ProviderId, setting: ProviderSetting) {
        state.update { it + (id to setting) }
    }
}
