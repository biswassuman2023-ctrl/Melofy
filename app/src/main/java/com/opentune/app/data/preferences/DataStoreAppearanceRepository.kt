package com.opentune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.SettingsColour
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** The DataStore file that holds how the app looks. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppearanceDataStore

/**
 * Stores the appearance as four preference keys. A missing or unknown value is the default, and so
 * is a file that can't be read: the app's first screen waits for this and must always get an answer.
 */
class DataStoreAppearanceRepository @Inject constructor(
    @param:AppearanceDataStore private val dataStore: DataStore<Preferences>,
) : AppearanceRepository {

    override val appearance: Flow<Appearance> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it.toAppearance() }

    override suspend fun update(change: (Appearance) -> Appearance) {
        dataStore.edit { saved ->
            val new = change(saved.toAppearance())
            saved[THEME] = new.theme.name
            saved[SOLID_PANELS] = new.solidPanels
            saved[LESS_MOTION] = new.lessMotion
            saved[SETTINGS_COLOUR] = new.settingsColour.name
        }
    }

    private fun Preferences.toAppearance(): Appearance {
        val default = Appearance()
        return Appearance(
            theme = ThemeChoice.entries.firstOrNull { it.name == this[THEME] } ?: default.theme,
            solidPanels = this[SOLID_PANELS] ?: default.solidPanels,
            lessMotion = this[LESS_MOTION] ?: default.lessMotion,
            settingsColour = SettingsColour.entries.firstOrNull { it.name == this[SETTINGS_COLOUR] } ?: default.settingsColour,
        )
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val SOLID_PANELS = booleanPreferencesKey("solid_panels")
        val LESS_MOTION = booleanPreferencesKey("less_motion")
        val SETTINGS_COLOUR = stringPreferencesKey("settings_colour")
    }
}
