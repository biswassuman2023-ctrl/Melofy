package com.opentune.app.data.di

import com.opentune.app.data.sync.LibrarySyncer
import com.opentune.app.data.sync.SyncLibrary
import com.opentune.app.domain.repository.AccountGone
import com.opentune.app.domain.repository.LibrarySync
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Synchronising the library (CLAUDE.md §7.22). What reaches outside the app is in [AccountModule]. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class SyncModule {
    @Binds
    abstract fun bindSync(syncer: LibrarySyncer): LibrarySync

    @Binds
    abstract fun bindGone(library: SyncLibrary): AccountGone
}
