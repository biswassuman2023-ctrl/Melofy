package com.opentune.app.data.di

import com.opentune.app.data.backup.LibraryBackup
import com.opentune.app.data.browse.OwnServerLibraryRepository
import com.opentune.app.data.preferences.DataStoreAppearanceRepository
import com.opentune.app.data.preferences.DataStoreHistorySettingRepository
import com.opentune.app.data.preferences.DataStoreLibraryViewRepository
import com.opentune.app.data.preferences.DataStoreLyricsProviderSettingsRepository
import com.opentune.app.data.preferences.DataStoreLyricsSettingRepository
import com.opentune.app.data.preferences.DataStorePlaybackProviderSettingsRepository
import com.opentune.app.data.preferences.DataStorePlaybackSettingsRepository
import com.opentune.app.data.preferences.DataStoreProviderSettingsRepository
import com.opentune.app.data.preferences.SystemAppIcon
import com.opentune.app.data.repository.DefaultCatalogRepository
import com.opentune.app.data.repository.DefaultLyricsRepository
import com.opentune.app.data.repository.RoomFavouritesRepository
import com.opentune.app.data.repository.RoomPlayHistoryRepository
import com.opentune.app.data.repository.RoomPlaybackQueueRepository
import com.opentune.app.data.repository.RoomSearchHistoryRepository
import com.opentune.app.data.repository.RoomSongIdentityRepository
import com.opentune.app.data.repository.RoomSongMatchRepository
import com.opentune.app.data.repository.RoomUserPlaylistRepository
import com.opentune.app.domain.repository.AppIconRepository
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.CatalogRepository
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.HistorySettingRepository
import com.opentune.app.domain.repository.LibraryRestore
import com.opentune.app.domain.repository.LibraryViewRepository
import com.opentune.app.domain.repository.LyricsProviderSettingsRepository
import com.opentune.app.domain.repository.LyricsRepository
import com.opentune.app.domain.repository.LyricsSettingRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.PlaybackProviderSettingsRepository
import com.opentune.app.domain.repository.PlaybackQueueRepository
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import com.opentune.app.domain.repository.ProviderSettingsRepository
import com.opentune.app.domain.repository.SearchHistoryRepository
import com.opentune.app.domain.repository.ServerLibraryRepository
import com.opentune.app.domain.repository.SongIdentityRepository
import com.opentune.app.domain.repository.SongMatchRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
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
    abstract fun bindPlaybackSettingsRepository(impl: DataStorePlaybackSettingsRepository): PlaybackSettingsRepository

    @Binds
    abstract fun bindAppIconRepository(impl: SystemAppIcon): AppIconRepository

    @Binds
    abstract fun bindAppearanceRepository(impl: DataStoreAppearanceRepository): AppearanceRepository

    @Binds
    abstract fun bindFavouritesRepository(impl: RoomFavouritesRepository): FavouritesRepository

    @Binds
    abstract fun bindPlayHistoryRepository(impl: RoomPlayHistoryRepository): PlayHistoryRepository

    @Binds
    abstract fun bindUserPlaylistRepository(impl: RoomUserPlaylistRepository): UserPlaylistRepository

    @Binds
    abstract fun bindHistorySettingRepository(impl: DataStoreHistorySettingRepository): HistorySettingRepository

    @Binds
    abstract fun bindLibraryViewRepository(impl: DataStoreLibraryViewRepository): LibraryViewRepository

    @Binds
    abstract fun bindLyricsRepository(impl: DefaultLyricsRepository): LyricsRepository

    @Binds
    abstract fun bindLyricsSettingRepository(impl: DataStoreLyricsSettingRepository): LyricsSettingRepository

    @Binds
    abstract fun bindLyricsProviderSettingsRepository(
        impl: DataStoreLyricsProviderSettingsRepository,
    ): LyricsProviderSettingsRepository

    @Binds
    abstract fun bindLibraryRestore(impl: LibraryBackup): LibraryRestore

    @Binds
    abstract fun bindServerLibrary(impl: OwnServerLibraryRepository): ServerLibraryRepository
}
