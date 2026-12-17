package com.opentune.app.data.di

import com.opentune.app.data.backup.AndroidChosenFiles
import com.opentune.app.data.backup.ChosenFiles
import com.opentune.app.data.backup.LibraryCopy
import com.opentune.app.data.importing.RoomPlaylistImportRepository
import com.opentune.app.domain.repository.LibraryCopyRepository
import com.opentune.app.domain.repository.PlaylistImportRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Files the user chooses: a copy of the library, and playlists from elsewhere (CLAUDE.md §4.6). */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class ImportModule {

    @Binds
    abstract fun bindFiles(impl: AndroidChosenFiles): ChosenFiles

    @Binds
    abstract fun bindLibraryCopy(impl: LibraryCopy): LibraryCopyRepository

    @Binds
    abstract fun bindPlaylistImports(impl: RoomPlaylistImportRepository): PlaylistImportRepository
}
