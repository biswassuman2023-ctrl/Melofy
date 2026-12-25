package com.opentune.app.provider.opensubsonic

import android.content.Context
import com.opentune.app.domain.repository.CoverAddresses
import com.opentune.app.domain.repository.MusicServerRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.PlaybackProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.io.File

/** Registers the user's own music server (CLAUDE.md §8.9). It does nothing until they sign in to one. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class OpenSubsonicModule {

    @Binds
    @IntoSet
    abstract fun bindCatalogProvider(provider: OpenSubsonicProvider): CatalogProvider

    @Binds
    @IntoSet
    abstract fun bindPlaybackProvider(provider: OpenSubsonicProvider): PlaybackProvider

    @Binds
    abstract fun bindServer(server: OpenSubsonicServer): MusicServerRepository

    @Binds
    abstract fun bindCovers(covers: SignedCovers): CoverAddresses

    @Binds
    abstract fun bindFlacDecoder(decoder: AndroidFlacDecoder): FlacDecoder
}

/** What tests replace: where the sign-in is kept. Android never backs this folder up. */
@Module
@InstallIn(SingletonComponent::class)
internal object ServerAccountModule {

    @Provides
    @ServerAccountFile
    fun provideAccountFile(@ApplicationContext context: Context): File = File(context.noBackupFilesDir, "music-server")
}
