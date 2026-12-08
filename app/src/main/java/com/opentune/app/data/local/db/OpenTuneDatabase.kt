package com.opentune.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.opentune.app.data.local.dao.SearchHistoryDao
import com.opentune.app.data.local.dao.SongIdentityDao
import com.opentune.app.data.local.entity.SearchHistoryEntity
import com.opentune.app.data.local.entity.SongIdentityEntity

/**
 * App database. Every version bump needs a Migration in [OpenTuneMigrations], a committed
 * schema in app/schemas and a migration test. Never use destructive migration in release.
 */
@Database(
    entities = [SongIdentityEntity::class, SearchHistoryEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class OpenTuneDatabase : RoomDatabase() {
    abstract fun songIdentityDao(): SongIdentityDao
    abstract fun searchHistoryDao(): SearchHistoryDao

    companion object {
        const val NAME = "opentune.db"
    }
}
