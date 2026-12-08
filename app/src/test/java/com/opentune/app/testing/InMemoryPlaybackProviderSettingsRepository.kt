package com.opentune.app.testing

import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.repository.PlaybackProviderSettingsRepository
import com.opentune.app.domain.repository.ProviderSettingsRepository

class InMemoryPlaybackProviderSettingsRepository(
    initial: Map<ProviderId, ProviderSetting> = emptyMap(),
) : PlaybackProviderSettingsRepository,
    ProviderSettingsRepository by InMemoryProviderSettingsRepository(initial)
