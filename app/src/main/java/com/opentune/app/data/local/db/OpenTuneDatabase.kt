package com.opentune.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.opentune.app.data.local.dao.PlaybackQueueDao
import com.opentune.app.data.local.dao.SearchHistoryDao
import com.opentune.app.data.local.dao.SongIdentityDao
import com.opentune.app.data.local.dao.SongMatchDao
import com.opentune.app.data.local.entity.PlaybackStateEntity
import com.opentune.app.data.local.entity.QueueItemEntity
import com.opentune.app.data.local.entity.SearchHistoryEntity
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.data.local.entity.SongMatchEntity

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
    ],
    version = 3,
    exportSchema = true,
)
abstract class OpenTuneDatabase : RoomDatabase() {
    abstract fun songIdentityDao(): SongIdentityDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun songMatchDao(): SongMatchDao
    abstract fun playbackQueueDao(): PlaybackQueueDao

    companion object {
        const val NAME = "opentune.db"
    }
}
