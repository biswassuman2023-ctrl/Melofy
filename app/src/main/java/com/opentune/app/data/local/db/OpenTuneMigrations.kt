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

    /**
     * Phase 5: adds the personal library (`song`, `favourite`, `play_history`, `playlist`,
     * `playlist_song`), all empty. Existing tables are untouched. The SQL is the exported schema
     * `4.json`'s.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) = LIBRARY_TABLES.forEach(db::execSQL)
    }

    private val LIBRARY_TABLES = listOf(
        "CREATE TABLE IF NOT EXISTS `song` (" +
            "`song_id` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT, `album` TEXT, `artwork_url` TEXT, " +
            "`duration_ms` INTEGER, `isrc` TEXT, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`song_id`))",
        "CREATE TABLE IF NOT EXISTS `favourite` (" +
            "`song_id` TEXT NOT NULL, `added_at` INTEGER NOT NULL, PRIMARY KEY(`song_id`), $SONG_KEY)",
        "CREATE TABLE IF NOT EXISTS `play_history` (" +
            "`song_id` TEXT NOT NULL, `last_played_at` INTEGER NOT NULL, `play_count` INTEGER NOT NULL, " +
            "PRIMARY KEY(`song_id`), $SONG_KEY)",
        "CREATE INDEX IF NOT EXISTS `index_play_history_last_played_at` ON `play_history` (`last_played_at`)",
        "CREATE TABLE IF NOT EXISTS `playlist` (" +
            "`playlist_id` TEXT NOT NULL, `name` TEXT NOT NULL, `created_at` INTEGER NOT NULL, " +
            "`updated_at` INTEGER NOT NULL, PRIMARY KEY(`playlist_id`))",
        "CREATE TABLE IF NOT EXISTS `playlist_song` (" +
            "`playlist_id` TEXT NOT NULL, `song_id` TEXT NOT NULL, `position` INTEGER NOT NULL, " +
            "`added_at` INTEGER NOT NULL, PRIMARY KEY(`playlist_id`, `song_id`), " +
            "FOREIGN KEY(`playlist_id`) REFERENCES `playlist`(`playlist_id`) ON UPDATE NO ACTION ON DELETE CASCADE , $SONG_KEY)",
        "CREATE INDEX IF NOT EXISTS `index_playlist_song_song_id` ON `playlist_song` (`song_id`)",
        "CREATE INDEX IF NOT EXISTS `index_playlist_song_playlist_id_position` ON `playlist_song` (`playlist_id`, `position`)",
    )

    /**
     * Phase 6: adds `lyrics` (what the lyrics sources answered) and `lyrics_offset`, both empty.
     * Existing tables are untouched. The SQL is the exported schema `5.json`'s.
     */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `lyrics` (" +
                    "`song_id` TEXT NOT NULL, `provider_id` TEXT NOT NULL, `outcome` TEXT NOT NULL, `format` TEXT, " +
                    "`text` TEXT, `source_url` TEXT, `contributor` TEXT, `contributor_url` TEXT, `fetched_at` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`song_id`, `provider_id`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `lyrics_offset` (" +
                    "`song_id` TEXT NOT NULL, `provider_id` TEXT NOT NULL, `offset_ms` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`song_id`, `provider_id`))",
            )
        }
    }

    /**
     * Phase 7: adds the downloads (`download`, `download_owner`) and the playlist imports
     * (`playlist_import`, `playlist_import_song`), all empty. Existing tables are untouched. The SQL
     * is the exported schema `6.json`'s.
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) = DOWNLOAD_AND_IMPORT_TABLES.forEach(db::execSQL)
    }

    private val DOWNLOAD_AND_IMPORT_TABLES = listOf(
        "CREATE TABLE IF NOT EXISTS `download` (" +
            "`song_id` TEXT NOT NULL, `provider_id` TEXT NOT NULL, `external_id` TEXT NOT NULL, `state` TEXT NOT NULL, " +
            "`problem` TEXT, `file_name` TEXT, `bytes` INTEGER, `requested_at` INTEGER NOT NULL, PRIMARY KEY(`song_id`), $SONG_KEY)",
        "CREATE TABLE IF NOT EXISTS `download_owner` (" +
            "`owner` TEXT NOT NULL, `song_id` TEXT NOT NULL, PRIMARY KEY(`owner`, `song_id`), " +
            "FOREIGN KEY(`song_id`) REFERENCES `download`(`song_id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_download_owner_song_id` ON `download_owner` (`song_id`)",
        "CREATE TABLE IF NOT EXISTS `playlist_import` (" +
            "`import_id` TEXT NOT NULL, `name` TEXT NOT NULL, `playlist_id` TEXT, `created_at` INTEGER NOT NULL, " +
            "PRIMARY KEY(`import_id`))",
        "CREATE TABLE IF NOT EXISTS `playlist_import_song` (" +
            "`import_id` TEXT NOT NULL, `position` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, " +
            "`album` TEXT, `state` TEXT NOT NULL, PRIMARY KEY(`import_id`, `position`), " +
            "FOREIGN KEY(`import_id`) REFERENCES `playlist_import`(`import_id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    )

    /**
     * Phase 9, Stage 2: a playlist from a link waits in the same two tables as one from a file, with
     * more columns. They are all empty for the rows already there, which stay as they are.
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            listOf("source TEXT", "source_id TEXT", "owner TEXT", "artwork_url TEXT", "total INTEGER", "next_page TEXT", "stage TEXT")
                .forEach { db.execSQL("ALTER TABLE playlist_import ADD COLUMN $it") }
            listOf("external_id TEXT", "artwork_url TEXT", "duration_ms INTEGER")
                .forEach { db.execSQL("ALTER TABLE playlist_import_song ADD COLUMN $it") }
        }
    }

    /**
     * Phase 9, Stage 3: a song from Spotify's file keeps the recording found for it, the other ones
     * that came up, and whether it is ticked. Imports begun before stay: one whose playlist was made
     * already counts as done, and its songs that were never looked for are said to be so.
     */
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE playlist_import_song ADD COLUMN picked INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE playlist_import_song ADD COLUMN found TEXT")
            db.execSQL("ALTER TABLE playlist_import_song ADD COLUMN choices TEXT")
            db.execSQL("UPDATE playlist_import SET stage = CASE WHEN playlist_id IS NULL THEN 'READ' ELSE 'DONE' END WHERE source IS NULL")
        }
    }

    /**
     * Phase 9, Stage 5: what synchronising needs (CLAUDE.md §7.22). Only new, empty tables: no row
     * that was here is read, changed or moved. The triggers are made when the database opens.
     */
    val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            listOf(
                "CREATE TABLE IF NOT EXISTS `sync_state` (`id` INTEGER NOT NULL, `owner` TEXT, " +
                    "`phone` TEXT NOT NULL, `turn` INTEGER NOT NULL, `applying` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `sync_account` (`owner` TEXT NOT NULL, `email` TEXT, " +
                    "`applied_rev` INTEGER NOT NULL, `pulled_rev` INTEGER NOT NULL, `needs_merge` INTEGER NOT NULL, " +
                    "`last_stamp` INTEGER NOT NULL, `synced_at` INTEGER, `same_name` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`owner`))",
                "CREATE TABLE IF NOT EXISTS `sync_change` (`seq` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`owner` TEXT NOT NULL, `kind` TEXT NOT NULL, `playlist_id` TEXT NOT NULL, " +
                    "`song_id` TEXT NOT NULL, `changed_at` INTEGER NOT NULL, `base_rev` INTEGER NOT NULL, " +
                    "`is_first` INTEGER NOT NULL)",
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_sync_change_owner_kind_playlist_id_song_id` ON " +
                    "`sync_change` (`owner`, `kind`, `playlist_id`, `song_id`)",
                "CREATE TABLE IF NOT EXISTS `sync_rank` (`owner` TEXT NOT NULL, `playlist_id` TEXT NOT NULL, " +
                    "`song_id` TEXT NOT NULL, `rank` TEXT NOT NULL, PRIMARY KEY(`owner`, `playlist_id`, `song_id`))",
                "CREATE TABLE IF NOT EXISTS `sync_inbox` (`owner` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                    "`playlist_id` TEXT NOT NULL, `song_key` TEXT NOT NULL, `body` TEXT NOT NULL, " +
                    "PRIMARY KEY(`owner`, `kind`, `playlist_id`, `song_key`))",
                "CREATE TABLE IF NOT EXISTS `aside_favourite` (`owner` TEXT NOT NULL, `song_id` TEXT NOT NULL, " +
                    "`added_at` INTEGER NOT NULL, PRIMARY KEY(`owner`, `song_id`))",
                "CREATE TABLE IF NOT EXISTS `aside_playlist` (`owner` TEXT NOT NULL, " +
                    "`playlist_id` TEXT NOT NULL, `name` TEXT NOT NULL, `created_at` INTEGER NOT NULL, " +
                    "`updated_at` INTEGER NOT NULL, PRIMARY KEY(`owner`, `playlist_id`))",
                "CREATE TABLE IF NOT EXISTS `aside_playlist_song` (`owner` TEXT NOT NULL, " +
                    "`playlist_id` TEXT NOT NULL, `song_id` TEXT NOT NULL, `position` INTEGER NOT NULL, " +
                    "`added_at` INTEGER NOT NULL, PRIMARY KEY(`owner`, `playlist_id`, `song_id`))",
                "CREATE INDEX IF NOT EXISTS `index_aside_playlist_song_song_id` ON `aside_playlist_song` " +
                    "(`song_id`)",
            ).forEach(db::execSQL)
        }
    }

    /** Phase 9, Stage 6: settings and what was played, in the account too if the user wants (CLAUDE.md §7.26). Off for everybody, and nothing that was here changes. */
    val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            listOf(
                "ALTER TABLE `sync_account` ADD COLUMN `settings_on` INTEGER NOT NULL DEFAULT 0",
                "ALTER TABLE `sync_account` ADD COLUMN `history_on` INTEGER NOT NULL DEFAULT 0",
                "ALTER TABLE `sync_account` ADD COLUMN `history_rev` INTEGER",
                "CREATE TABLE IF NOT EXISTS `aside_play` (`owner` TEXT NOT NULL, `song_id` TEXT NOT NULL, " +
                    "`last_played_at` INTEGER NOT NULL, `play_count` INTEGER NOT NULL, PRIMARY KEY(`owner`, `song_id`))",
                "CREATE TABLE IF NOT EXISTS `play_sync` (`owner` TEXT NOT NULL, `song_id` TEXT NOT NULL, " +
                    "`others` INTEGER NOT NULL, `sent` INTEGER NOT NULL, `own_at` INTEGER NOT NULL, PRIMARY KEY(`owner`, `song_id`))",
                "CREATE TABLE IF NOT EXISTS `play_forget` (`owner` TEXT NOT NULL, `song_id` TEXT NOT NULL, " +
                    "`at` INTEGER NOT NULL, `made_at` INTEGER NOT NULL, PRIMARY KEY(`owner`, `song_id`))",
                "CREATE TABLE IF NOT EXISTS `setting_sync` (`owner` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                    "`value` TEXT NOT NULL, `stamp` INTEGER NOT NULL, `changed_at` INTEGER, PRIMARY KEY(`owner`, `name`))",
            ).forEach(db::execSQL)
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
}

private const val SONG_KEY =
    "FOREIGN KEY(`song_id`) REFERENCES `song`(`song_id`) ON UPDATE NO ACTION ON DELETE NO ACTION "
