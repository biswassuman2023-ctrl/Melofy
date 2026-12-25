package com.opentune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.domain.repository.HistorySettingRepository
import com.opentune.app.domain.repository.LibraryViewRepository
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The DataStore file that holds whether plays are remembered. Android's backup includes it. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class HistorySettingDataStore

/** The DataStore file that holds how the library's lists were last shown. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LibraryViewDataStore

/**
 * On when nothing was chosen. A file that can't be read counts as **off**: the user may have turned
 * remembering off, and then nothing may be recorded.
 */
class DataStoreHistorySettingRepository @Inject constructor(
    @param:HistorySettingDataStore private val dataStore: DataStore<Preferences>,
) : HistorySettingRepository {

    override val rememberPlays: Flow<Boolean> = dataStore.data
        .map { it[REMEMBER] ?: true }
        .catch { error -> if (error is IOException) emit(false) else throw error }
        .distinctUntilChanged()

    override suspend fun setRememberPlays(enabled: Boolean) {
        dataStore.edit { it[REMEMBER] = enabled }
    }
}

private val REMEMBER = booleanPreferencesKey("remember_plays")

/** What a damaged file is begun again with: the user may have turned it off. */
internal fun historyOff(): Preferences = preferencesOf(REMEMBER to false)

class DataStoreLibraryViewRepository @Inject constructor(
    @param:LibraryViewDataStore private val dataStore: DataStore<Preferences>,
) : LibraryViewRepository {

    override val favouritesSort: Flow<FavouritesSort> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { saved -> FavouritesSort.entries.firstOrNull { it.name == saved[SORT] } ?: FavouritesSort.RECENTLY_ADDED }
        .distinctUntilChanged()

    override suspend fun setFavouritesSort(sort: FavouritesSort) {
        dataStore.edit { it[SORT] = sort.name }
    }

    private companion object {
        val SORT = stringPreferencesKey("favourites_sort")
    }
}
