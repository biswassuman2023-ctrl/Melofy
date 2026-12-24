package com.opentune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The DataStore file that holds how songs should sound. Android's backup includes it. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PlaybackSettingsDataStore

/** A value that is missing or unknown, or a file that can't be read, gives the default, so a song can always start. */
class DataStorePlaybackSettingsRepository @Inject constructor(
    @param:PlaybackSettingsDataStore private val dataStore: DataStore<Preferences>,
) : PlaybackSettingsRepository {

    override val settings: Flow<PlaybackSettings> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it.toSettings() }
        .distinctUntilChanged()

    override suspend fun update(change: (PlaybackSettings) -> PlaybackSettings) {
        dataStore.edit { saved ->
            val new = change(saved.toSettings())
            saved[WIFI] = new.wifiQuality.name
            saved[MOBILE] = new.mobileQuality.name
            saved[OUTPUT] = new.output.name
            saved[SKIP_SILENCE] = new.skipSilence
            saved[DOWNLOAD_ON_MOBILE] = new.downloadOnMobile
            saved[PREFER_SERVER] = new.preferOwnServer
        }
    }

    private fun Preferences.toSettings(): PlaybackSettings {
        val default = PlaybackSettings()
        return default.copy(
            wifiQuality = QualityChoice.entries.firstOrNull { it.name == this[WIFI] } ?: default.wifiQuality,
            mobileQuality = QualityChoice.entries.firstOrNull { it.name == this[MOBILE] } ?: default.mobileQuality,
            // Never both, whatever the file says: the output wins.
            skipSilence = this[SKIP_SILENCE] ?: default.skipSilence,
            downloadOnMobile = this[DOWNLOAD_ON_MOBILE] ?: default.downloadOnMobile,
            preferOwnServer = this[PREFER_SERVER] ?: default.preferOwnServer,
        ).withOutput(OutputFormat.entries.firstOrNull { it.name == this[OUTPUT] } ?: default.output)
    }

    private companion object {
        val WIFI = stringPreferencesKey("wifi_quality")
        val MOBILE = stringPreferencesKey("mobile_quality")
        val OUTPUT = stringPreferencesKey("output_format")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val PREFER_SERVER = booleanPreferencesKey("prefer_own_server")
        val DOWNLOAD_ON_MOBILE = booleanPreferencesKey("download_on_mobile")
    }
}
