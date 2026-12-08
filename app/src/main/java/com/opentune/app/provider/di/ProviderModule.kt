package com.opentune.app.provider.di

import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.PlaybackProvider
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/**
 * Declares the sets of catalogue and playback providers. Each approved provider contributes
 * itself from its own package with `@Binds @IntoSet`; until then the sets are empty.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ProviderModule {

    @Multibinds
    abstract fun catalogProviders(): Set<CatalogProvider>

    @Multibinds
    abstract fun playbackProviders(): Set<PlaybackProvider>
}
