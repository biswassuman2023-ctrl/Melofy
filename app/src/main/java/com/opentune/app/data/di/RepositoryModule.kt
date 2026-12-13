package com.opentune.app.data.di

import com.opentune.app.data.preferences.DataStoreAppearanceRepository
import com.opentune.app.data.preferences.DataStorePlaybackProviderSettingsRepository
import com.opentune.app.data.preferences.DataStoreProviderSettingsRepository
import com.opentune.app.data.repository.DefaultCatalogRepository
import com.opentune.app.data.repository.RoomPlaybackQueueRepository
import com.opentune.app.data.repository.RoomSearchHistoryRepository
import com.opentune.app.data.repository.RoomSongIdentityRepository
import com.opentune.app.data.repository.RoomSongMatchRepository
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.CatalogRepository
import com.opentune.app.domain.repository.PlaybackQueueRepository
import com.opentune.app.domain.repository.PlaybackProviderSettingsRepository
import com.opentune.app.domain.repository.ProviderSettingsRepository
import com.opentune.app.domain.repository.SearchHistoryRepository
import com.opentune.app.domain.repository.SongIdentityRepository
import com.opentune.app.domain.repository.SongMatchRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    abstract fun bindCatalogRepository(impl: DefaultCatalogRepository): CatalogRepository

    @Binds
    abstract fun bindSongIdentityRepository(impl: RoomSongIdentityRepository): SongIdentityRepository

    @Binds
    abstract fun bindSearchHistoryRepository(impl: RoomSearchHistoryRepository): SearchHistoryRepository

    @Binds
    abstract fun bindSongMatchRepository(impl: RoomSongMatchRepository): SongMatchRepository

    @Binds
    abstract fun bindPlaybackQueueRepository(impl: RoomPlaybackQueueRepository): PlaybackQueueRepository

    @Binds
    abstract fun bindProviderSettingsRepository(
        impl: DataStoreProviderSettingsRepository,
    ): ProviderSettingsRepository

    @Binds
    abstract fun bindPlaybackProviderSettingsRepository(
        impl: DataStorePlaybackProviderSettingsRepository,
    ): PlaybackProviderSettingsRepository

    @Binds
    abstract fun bindAppearanceRepository(impl: DataStoreAppearanceRepository): AppearanceRepository
}
