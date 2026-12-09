package com.opentune.app.data.local.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * All schema migrations, in version order. Add `Migration(n, n + 1)` here together with a test
 * in `OpenTuneDatabaseMigrationTest`.
 */
object OpenTuneMigrations {

    /** 3E.3: adds `song_match` (accepted cross-provider matches). Existing tables are untouched. */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `song_match` (" +
                    "`song_id` TEXT NOT NULL, `provider_id` TEXT NOT NULL, `external_id` TEXT NOT NULL, " +
                    "`confidence` REAL NOT NULL, `matcher_version` INTEGER NOT NULL, `matched_at` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`song_id`, `provider_id`))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_song_match_provider_id_external_id` " +
                    "ON `song_match` (`provider_id`, `external_id`)",
            )
        }
    }

    /**
     * 3G: adds `queue_item` and `playback_state` (the saved playback queue). Existing tables are
     * untouched. The SQL is the exported schema `3.json`'s.
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `queue_item` (" +
                    "`position` INTEGER NOT NULL, `song_id` TEXT NOT NULL, `song_uri` TEXT NOT NULL, " +
                    "`title` TEXT, `artist` TEXT, `album` TEXT, `artwork_url` TEXT, `duration_ms` INTEGER, " +
                    "`shuffle_position` INTEGER, PRIMARY KEY(`position`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `playback_state` (" +
                    "`id` INTEGER NOT NULL, `format_version` INTEGER NOT NULL, `queue_length` INTEGER NOT NULL, " +
                    "`current_index` INTEGER NOT NULL, `current_song_id` TEXT, `position_ms` INTEGER NOT NULL, " +
                    "`shuffle_enabled` INTEGER NOT NULL, `repeat_mode` TEXT NOT NULL, `saved_at` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))",
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
}
