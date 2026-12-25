package com.opentune.app.data.di

import android.content.Context
import com.opentune.app.data.search.FileSearchedSongs
import com.opentune.app.data.search.SearchedSongsFile
import com.opentune.app.domain.repository.SearchedSongsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File

/** The songs picked from Search, and where they are kept (not named in the backup rules, so never backed up). */
@Module
@InstallIn(SingletonComponent::class)
abstract class SearchedSongsModule {
    @Binds
    abstract fun bindSearchedSongs(impl: FileSearchedSongs): SearchedSongsRepository

    companion object {
        @Provides
        fun provideFile(@ApplicationContext context: Context) = SearchedSongsFile(File(context.filesDir, "search/songs.json"))
    }
}
