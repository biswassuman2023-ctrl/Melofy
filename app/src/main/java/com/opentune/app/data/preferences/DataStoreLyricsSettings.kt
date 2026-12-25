package com.opentune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesOf
import com.opentune.app.domain.repository.LyricsProviderSettingsRepository
import com.opentune.app.domain.repository.LyricsSettingRepository
import com.opentune.app.domain.repository.ProviderSettingsRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The DataStore file that holds whether lyrics are shown and which sources are asked. Android's backup includes it. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LyricsSettingsDataStore

/**
 * On when nothing was chosen. A file that can't be read counts as **off**: the user may have turned
 * lyrics off, and then nothing may be sent to a lyrics source.
 */
class DataStoreLyricsSettingRepository @Inject constructor(
    @param:LyricsSettingsDataStore private val dataStore: DataStore<Preferences>,
) : LyricsSettingRepository {

    override val showLyrics: Flow<Boolean> = dataStore.data
        .map { it[SHOW] ?: true }
        .catch { error -> if (error is IOException) emit(false) else throw error }
        .distinctUntilChanged()

    override suspend fun setShowLyrics(enabled: Boolean) {
        dataStore.edit { it[SHOW] = enabled }
    }
}

private val SHOW = booleanPreferencesKey("show_lyrics")

/** What a damaged settings file is begun again with. */
internal fun lyricsOff(): Preferences = preferencesOf(SHOW to false)

/** The sources' switches, in the same key format as the other providers' but in this file. */
class DataStoreLyricsProviderSettingsRepository @Inject constructor(
    @param:LyricsSettingsDataStore dataStore: DataStore<Preferences>,
) : LyricsProviderSettingsRepository,
    ProviderSettingsRepository by DataStoreProviderSettingsRepository(dataStore)
