package com.opentune.app.testing

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.opentune.app.data.di.DataStoreModule
import com.opentune.app.data.preferences.AppearanceDataStore
import com.opentune.app.data.preferences.HistorySettingDataStore
import com.opentune.app.data.preferences.LibraryViewDataStore
import com.opentune.app.data.preferences.LyricsSettingsDataStore
import com.opentune.app.data.preferences.PlaybackProviderSettingsDataStore
import com.opentune.app.data.preferences.PlaybackSettingsDataStore
import com.opentune.app.data.preferences.ProviderSettingsDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import java.util.UUID
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Test-only replacement for [DataStoreModule]. Hilt builds new singletons for every test, but
 * DataStore allows only one active instance per file in a process, so each test gets fresh files.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DataStoreModule::class])
object TestDataStoreModule {

    @Provides
    @Singleton
    @ProviderSettingsDataStore
    fun providerSettings(@ApplicationContext context: Context): DataStore<Preferences> = create(context, "provider_settings")

    @Provides
    @Singleton
    @PlaybackProviderSettingsDataStore
    fun playbackProviderSettings(@ApplicationContext context: Context): DataStore<Preferences> =
        create(context, "playback_provider_settings")

    @Provides
    @Singleton
    @AppearanceDataStore
    fun appearance(@ApplicationContext context: Context): DataStore<Preferences> = create(context, "appearance")

    @Provides
    @Singleton
    @HistorySettingDataStore
    fun historySetting(@ApplicationContext context: Context): DataStore<Preferences> = create(context, "history_setting")

    @Provides
    @Singleton
    @LibraryViewDataStore
    fun libraryView(@ApplicationContext context: Context): DataStore<Preferences> = create(context, "library_view")

    @Provides
    @Singleton
    @LyricsSettingsDataStore
    fun lyricsSettings(@ApplicationContext context: Context): DataStore<Preferences> = create(context, "lyrics_settings")

    @Provides
    @Singleton
    @PlaybackSettingsDataStore
    fun playbackSettings(@ApplicationContext context: Context): DataStore<Preferences> = create(context, "playback_settings")

    private fun create(context: Context, name: String): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
            File(context.cacheDir, "test-datastore/$name-${UUID.randomUUID()}.preferences_pb")
        }
}
