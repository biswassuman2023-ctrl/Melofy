package com.opentune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.opentune.app.domain.model.Appearance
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
 * Stores the appearance as three preference keys. A missing or unknown value is the default, and so
 * is a file that can't be read: the app's first screen waits for this and must always get an answer.
 */
class DataStoreAppearanceRepository @Inject constructor(
    @param:AppearanceDataStore private val dataStore: DataStore<Preferences>,
) : AppearanceRepository {

    override val appearance: Flow<Appearance> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it.toAppearance() }

    override suspend fun setTheme(theme: ThemeChoice) {
        dataStore.edit { it[THEME] = theme.name }
    }

    override suspend fun setSolidPanels(enabled: Boolean) {
        dataStore.edit { it[SOLID_PANELS] = enabled }
    }

    override suspend fun setLessMotion(enabled: Boolean) {
        dataStore.edit { it[LESS_MOTION] = enabled }
    }

    private fun Preferences.toAppearance(): Appearance {
        val default = Appearance()
        return Appearance(
            theme = ThemeChoice.entries.firstOrNull { it.name == this[THEME] } ?: default.theme,
            solidPanels = this[SOLID_PANELS] ?: default.solidPanels,
            lessMotion = this[LESS_MOTION] ?: default.lessMotion,
        )
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val SOLID_PANELS = booleanPreferencesKey("solid_panels")
        val LESS_MOTION = booleanPreferencesKey("less_motion")
    }
}
