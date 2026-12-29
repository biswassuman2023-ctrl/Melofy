package com.opentune.app.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.opentune.app.BuildConfig
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.data.preferences.settingsFile
import com.opentune.app.data.update.AndroidUpdateInstaller
import com.opentune.app.data.update.GitHubAppUpdates
import com.opentune.app.data.update.UpdateDataStore
import com.opentune.app.data.update.UpdateSettings
import com.opentune.app.data.update.updatesOff
import com.opentune.app.domain.repository.AppUpdateRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import java.io.File
import java.time.Clock
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.plus

/** Melofy's own updates. Replaced as a whole in device tests, which never ask GitHub. */
@Module
@InstallIn(SingletonComponent::class)
internal object UpdateModule {

    @Provides
    @Singleton
    @UpdateDataStore
    fun provideUpdateDataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher io: CoroutineDispatcher,
    ): DataStore<Preferences> = settingsFile(scope + io, instead = ::updatesOff) { context.preferencesDataStoreFile("app_updates") }

    @Provides
    @Singleton
    fun provideAppUpdates(
        @ApplicationContext context: Context,
        http: HttpClient,
        settings: UpdateSettings,
        installer: AndroidUpdateInstaller,
        clock: Clock,
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher io: CoroutineDispatcher,
    ): AppUpdateRepository = GitHubAppUpdates(http, settings, installer, File(context.filesDir, "updates"), BuildConfig.VERSION_NAME, clock, scope, io)
}
