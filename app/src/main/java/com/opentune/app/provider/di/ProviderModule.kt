package com.opentune.app.provider.di

import com.opentune.app.domain.repository.LyricsSourcesRepository
import com.opentune.app.domain.repository.MusicSourcesRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.LyricsProvider
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.registry.LyricsProviderRegistry
import com.opentune.app.provider.registry.RegistryMusicSources
import com.opentune.app.provider.resolver.CatalogMatchFallback
import com.opentune.app.provider.resolver.MatchFallback
import com.opentune.app.provider.resolver.PreferredSource
import com.opentune.app.provider.resolver.ServerFirst
import dagger.Binds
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

    @Multibinds
    abstract fun lyricsProviders(): Set<LyricsProvider>

    /** Cross-provider fallback for the playback resolver (CLAUDE.md §8.5). */
    @Binds
    abstract fun bindMatchFallback(impl: CatalogMatchFallback): MatchFallback

    @Binds
    abstract fun bindPreferredSource(impl: ServerFirst): PreferredSource

    /** The registries as Settings sees them (Phase 4 step 7). */
    @Binds
    abstract fun bindMusicSources(impl: RegistryMusicSources): MusicSourcesRepository

    @Binds
    abstract fun bindLyricsSources(impl: LyricsProviderRegistry): LyricsSourcesRepository
}
