package com.opentune.app.testing

import android.content.Context
import com.opentune.app.data.di.SearchedSongsModule
import com.opentune.app.data.search.FileSearchedSongs
import com.opentune.app.data.search.SearchedSongsFile
import com.opentune.app.domain.repository.SearchedSongsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import java.util.UUID

/** The real store of the songs picked from Search, on a new file for every test. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [SearchedSongsModule::class])
abstract class TestSearchedSongsModule {
    @Binds
    abstract fun bindSearchedSongs(impl: FileSearchedSongs): SearchedSongsRepository

    companion object {
        @Provides
        fun provideFile(@ApplicationContext context: Context) = SearchedSongsFile(File(context.cacheDir, "test-search/${UUID.randomUUID()}.json"))
    }
}
