package com.opentune.app.data.di

import android.content.Context
import androidx.room.Room
import com.opentune.app.data.local.dao.LyricsDao
import com.opentune.app.data.local.dao.PlaybackQueueDao
import com.opentune.app.data.local.dao.SearchHistoryDao
import com.opentune.app.data.local.dao.SongIdentityDao
import com.opentune.app.data.local.dao.SongMatchDao
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.db.OpenTuneMigrations
import com.opentune.app.data.sync.SyncTriggers
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): OpenTuneDatabase =
        Room.databaseBuilder(context, OpenTuneDatabase::class.java, OpenTuneDatabase.NAME)
            .addMigrations(*OpenTuneMigrations.ALL)
            .addCallback(SyncTriggers)
            .build()

    @Provides
    fun provideSongIdentityDao(database: OpenTuneDatabase): SongIdentityDao = database.songIdentityDao()

    @Provides
    fun provideSearchHistoryDao(database: OpenTuneDatabase): SearchHistoryDao = database.searchHistoryDao()

    @Provides
    fun provideSongMatchDao(database: OpenTuneDatabase): SongMatchDao = database.songMatchDao()

    @Provides
    fun providePlaybackQueueDao(database: OpenTuneDatabase): PlaybackQueueDao = database.playbackQueueDao()

    @Provides
    fun provideLyricsDao(database: OpenTuneDatabase): LyricsDao = database.lyricsDao()
}
