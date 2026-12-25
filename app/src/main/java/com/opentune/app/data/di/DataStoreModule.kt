package com.opentune.app.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.data.preferences.AppearanceDataStore
import com.opentune.app.data.preferences.HistorySettingDataStore
import com.opentune.app.data.preferences.LibraryViewDataStore
import com.opentune.app.data.preferences.LyricsSettingsDataStore
import com.opentune.app.data.preferences.PlaybackProviderSettingsDataStore
import com.opentune.app.data.preferences.PlaybackSettingsDataStore
import com.opentune.app.data.preferences.ProviderSettingsDataStore
import com.opentune.app.data.preferences.historyOff
import com.opentune.app.data.preferences.lyricsOff
import com.opentune.app.data.preferences.settingsFile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.plus

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {

    @Provides
    @Singleton
    @ProviderSettingsDataStore
    fun provideProviderSettingsDataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<Preferences> = settingsFile(scope + ioDispatcher) { context.preferencesDataStoreFile("provider_settings") }

    @Provides
    @Singleton
    @PlaybackProviderSettingsDataStore
    fun providePlaybackProviderSettingsDataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<Preferences> = settingsFile(scope + ioDispatcher) { context.preferencesDataStoreFile("playback_provider_settings") }

    @Provides
    @Singleton
    @AppearanceDataStore
    fun provideAppearanceDataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<Preferences> = settingsFile(scope + ioDispatcher) { context.preferencesDataStoreFile("appearance") }

    @Provides
    @Singleton
    @HistorySettingDataStore
    fun provideHistorySettingDataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<Preferences> = settingsFile(scope + ioDispatcher, instead = ::historyOff) { context.preferencesDataStoreFile("history_setting") }

    @Provides
    @Singleton
    @LibraryViewDataStore
    fun provideLibraryViewDataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<Preferences> = settingsFile(scope + ioDispatcher) { context.preferencesDataStoreFile("library_view") }

    @Provides
    @Singleton
    @LyricsSettingsDataStore
    fun provideLyricsSettingsDataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<Preferences> = settingsFile(
        scope + ioDispatcher,
        instead = ::lyricsOff, // Nothing may be sent to a lyrics source by mistake.
    ) { context.preferencesDataStoreFile("lyrics_settings") }

    @Provides
    @Singleton
    @PlaybackSettingsDataStore
    fun providePlaybackSettingsDataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<Preferences> = settingsFile(scope + ioDispatcher) { context.preferencesDataStoreFile("playback_settings") }
}
