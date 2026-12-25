package com.opentune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.File
import kotlinx.coroutines.CoroutineScope

/**
 * One file of settings. A file too damaged to read is begun again with [instead]; otherwise no choice
 * could ever be saved in it.
 */
internal fun settingsFile(
    scope: CoroutineScope,
    instead: () -> Preferences = ::emptyPreferences,
    file: () -> File,
): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    corruptionHandler = ReplaceFileCorruptionHandler { instead() },
    scope = scope,
    produceFile = file,
)
