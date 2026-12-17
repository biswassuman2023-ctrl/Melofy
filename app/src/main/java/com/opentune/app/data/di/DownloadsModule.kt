package com.opentune.app.data.di

import android.content.Context
import com.opentune.app.data.offline.DownloadFiles
import com.opentune.app.data.offline.DownloadScheduler
import com.opentune.app.data.offline.JobDownloadScheduler
import com.opentune.app.data.offline.RoomDownloadsRepository
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.OfflineSongs
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File

/** Songs kept on the phone (CLAUDE.md §4.5). */
@Module
@InstallIn(SingletonComponent::class)
abstract class DownloadsModule {

    @Binds
    abstract fun bindDownloads(impl: RoomDownloadsRepository): DownloadsRepository

    @Binds
    abstract fun bindOfflineSongs(impl: RoomDownloadsRepository): OfflineSongs
}

/** What tests replace: where the files are, and Android's scheduler. */
@Module
@InstallIn(SingletonComponent::class)
object DownloadPlacesModule {

    @Provides
    fun provideFiles(@ApplicationContext context: Context) = DownloadFiles(File(context.filesDir, "downloads"))

    @Provides
    fun provideScheduler(scheduler: JobDownloadScheduler): DownloadScheduler = scheduler
}
