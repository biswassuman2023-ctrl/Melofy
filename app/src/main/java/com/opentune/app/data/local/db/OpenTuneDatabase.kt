package com.opentune.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.opentune.app.data.local.dao.DownloadDao
import com.opentune.app.data.local.dao.FavouriteDao
import com.opentune.app.data.local.dao.LibrarySongDao
import com.opentune.app.data.local.dao.LyricsDao
import com.opentune.app.data.local.dao.PlayHistoryDao
import com.opentune.app.data.local.dao.PlaybackQueueDao
import com.opentune.app.data.local.dao.PlaylistDao
import com.opentune.app.data.local.dao.PlaylistImportDao
import com.opentune.app.data.local.dao.SearchHistoryDao
import com.opentune.app.data.local.dao.SongIdentityDao
import com.opentune.app.data.local.dao.SongMatchDao
import com.opentune.app.data.local.entity.DownloadEntity
import com.opentune.app.data.local.entity.DownloadOwnerEntity
import com.opentune.app.data.local.entity.FavouriteEntity
import com.opentune.app.data.local.entity.LyricsEntity
import com.opentune.app.data.local.entity.LyricsOffsetEntity
import com.opentune.app.data.local.entity.PlayHistoryEntity
import com.opentune.app.data.local.entity.PlaybackStateEntity
import com.opentune.app.data.local.entity.PlaylistEntity
import com.opentune.app.data.local.entity.PlaylistImportEntity
import com.opentune.app.data.local.entity.PlaylistImportSongEntity
import com.opentune.app.data.local.entity.PlaylistSongEntity
import com.opentune.app.data.local.entity.QueueItemEntity
import com.opentune.app.data.local.entity.SearchHistoryEntity
import com.opentune.app.data.local.entity.SongEntity
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.data.local.entity.SongMatchEntity
import com.opentune.app.data.local.dao.ExtrasSyncDao
import com.opentune.app.data.local.dao.SyncDao
import com.opentune.app.data.local.entity.AsideFavouriteEntity
import com.opentune.app.data.local.entity.AsidePlaylistEntity
import com.opentune.app.data.local.entity.AsidePlayEntity
import com.opentune.app.data.local.entity.AsidePlaylistSongEntity
import com.opentune.app.data.local.entity.PlayForgetEntity
import com.opentune.app.data.local.entity.PlaySyncEntity
import com.opentune.app.data.local.entity.SettingSyncEntity
import com.opentune.app.data.local.entity.SyncAccountEntity
import com.opentune.app.data.local.entity.SyncChangeEntity
import com.opentune.app.data.local.entity.SyncInboxEntity
import com.opentune.app.data.local.entity.SyncRankEntity
import com.opentune.app.data.local.entity.SyncStateEntity

/**
 * App database. Every version bump needs a Migration in [OpenTuneMigrations], a committed
 * schema in app/schemas and a migration test. Never use destructive migration in release.
 */
@Database(
    entities = [
        SongIdentityEntity::class,
        SearchHistoryEntity::class,
        SongMatchEntity::class,
        QueueItemEntity::class,
        PlaybackStateEntity::class,
        SongEntity::class,
        FavouriteEntity::class,
        PlayHistoryEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        LyricsEntity::class,
        LyricsOffsetEntity::class,
        DownloadEntity::class,
        DownloadOwnerEntity::class,
        PlaylistImportEntity::class,
        PlaylistImportSongEntity::class,
        SyncStateEntity::class,
        SyncAccountEntity::class,
        SyncChangeEntity::class,
        SyncRankEntity::class,
        SyncInboxEntity::class,
        AsideFavouriteEntity::class,
        AsidePlaylistEntity::class,
        AsidePlaylistSongEntity::class,
        AsidePlayEntity::class,
        PlaySyncEntity::class,
        PlayForgetEntity::class,
        SettingSyncEntity::class,
    ],
    version = 10,
    exportSchema = true,
)
abstract class OpenTuneDatabase : RoomDatabase() {
    abstract fun songIdentityDao(): SongIdentityDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun songMatchDao(): SongMatchDao
    abstract fun playbackQueueDao(): PlaybackQueueDao
    abstract fun librarySongDao(): LibrarySongDao
    abstract fun favouriteDao(): FavouriteDao
    abstract fun playHistoryDao(): PlayHistoryDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun downloadDao(): DownloadDao
    abstract fun playlistImportDao(): PlaylistImportDao
    abstract fun syncDao(): SyncDao

    abstract fun extrasSyncDao(): ExtrasSyncDao

    companion object {
        const val NAME = "opentune.db"
    }
}
