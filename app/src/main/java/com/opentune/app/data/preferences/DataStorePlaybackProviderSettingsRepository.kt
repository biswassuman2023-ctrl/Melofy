package com.opentune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.opentune.app.domain.repository.PlaybackProviderSettingsRepository
import com.opentune.app.domain.repository.ProviderSettingsRepository
import javax.inject.Inject
import javax.inject.Qualifier

/** The DataStore file that holds playback-provider settings (separate from catalogue settings). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PlaybackProviderSettingsDataStore

/**
 * Playback-provider settings. Reuses the catalogue settings' key format and parsing
 * ([DataStoreProviderSettingsRepository]) on a different DataStore file, so the two never mix.
 */
class DataStorePlaybackProviderSettingsRepository @Inject constructor(
    @param:PlaybackProviderSettingsDataStore dataStore: DataStore<Preferences>,
) : PlaybackProviderSettingsRepository,
    ProviderSettingsRepository by DataStoreProviderSettingsRepository(dataStore)
