package com.opentune.app.testing

import android.content.Context
import com.opentune.app.data.di.DownloadPlacesModule
import com.opentune.app.data.offline.DownloadFiles
import com.opentune.app.data.offline.DownloadScheduler
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import java.util.UUID
import javax.inject.Singleton

/** Gives every test a downloads folder of its own, and plans no jobs with Android. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DownloadPlacesModule::class])
object TestDownloadsModule {

    @Provides
    @Singleton
    fun files(@ApplicationContext context: Context) = DownloadFiles(File(context.cacheDir, "test-downloads/${UUID.randomUUID()}"))

    @Provides
    fun scheduler(): DownloadScheduler = DownloadScheduler { _, _ -> }
}
