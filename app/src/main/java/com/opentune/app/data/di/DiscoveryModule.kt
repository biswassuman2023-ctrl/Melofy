package com.opentune.app.data.di

import android.content.Context
import com.opentune.app.data.discovery.CatalogDiscoveryRepository
import com.opentune.app.data.discovery.DiscoveryFiles
import com.opentune.app.domain.repository.DiscoveryRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File

/** Songs to discover on Home, and where they are kept (not named in the backup rules, so never backed up). */
@Module
@InstallIn(SingletonComponent::class)
abstract class DiscoveryModule {
    @Binds
    abstract fun bindDiscovery(impl: CatalogDiscoveryRepository): DiscoveryRepository

    companion object {
        @Provides
        fun provideDiscoveryFiles(@ApplicationContext context: Context) = DiscoveryFiles(File(context.filesDir, "discover/songs.json"))
    }
}
