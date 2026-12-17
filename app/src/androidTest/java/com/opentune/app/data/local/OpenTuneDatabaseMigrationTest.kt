package com.opentune.app.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.db.OpenTuneMigrations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migration safety net. Validates every exported schema in app/schemas against the
 * migrations in [OpenTuneMigrations]. When adding version N+1, add a test that creates
 * version N, inserts data, migrates and checks the data.
 */
@RunWith(AndroidJUnit4::class)
class OpenTuneDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OpenTuneDatabase::class.java,
    )

    @Test
    fun version1SchemaMatchesExportedSchema() {
        helper.createDatabase(TEST_DB, 1).close()

        helper.runMigrationsAndValidate(TEST_DB, 1, true, *OpenTuneMigrations.ALL).close()
    }

    @Test
    fun migration1To2KeepsSongIdentitiesAndAddsAnEmptySongMatchTable() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL("INSERT INTO song_identity (song_id, provider_id, external_id) VALUES ('s1', 'youtube', 'abc')")
            execSQL("INSERT INTO search_history (normalized_query, query, searched_at) VALUES ('hold on', 'Hold On', 5)")
            close()
        }

        helper.runMigrationsAndValidate(TEST_DB, 2, true, *OpenTuneMigrations.ALL).use { db ->
            db.query("SELECT song_id, provider_id, external_id FROM song_identity").use { cursor ->
                assertEquals(1, cursor.count)
                assertTrue(cursor.moveToFirst())
                assertEquals("s1", cursor.getString(0))
                assertEquals("youtube", cursor.getString(1))
                assertEquals("abc", cursor.getString(2))
            }
            db.query("SELECT COUNT(*) FROM search_history").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM song_match").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            db.execSQL(
                "INSERT INTO song_match (song_id, provider_id, external_id, confidence, matcher_version, matched_at) " +
                    "VALUES ('s1', 'beta', 'b1', 0.9, 1, 1000)",
            )
        }
    }

    @Test
    fun migration2To3KeepsEveryRowAndAddsEmptyQueueTables() {
        helper.createDatabase(TEST_DB, 2).apply {
            execSQL("INSERT INTO song_identity (song_id, provider_id, external_id) VALUES ('s1', 'youtube', 'abc')")
            execSQL("INSERT INTO search_history (normalized_query, query, searched_at) VALUES ('hold on', 'Hold On', 5)")
            execSQL(
                "INSERT INTO song_match (song_id, provider_id, external_id, confidence, matcher_version, matched_at) " +
                    "VALUES ('s1', 'beta', 'b1', 0.9, 1, 1000)",
            )
            close()
        }

        helper.runMigrationsAndValidate(TEST_DB, 3, true, *OpenTuneMigrations.ALL).use { db ->
            assertRows(db, "SELECT song_id, provider_id, external_id FROM song_identity", listOf("s1", "youtube", "abc"))
            assertRows(db, "SELECT normalized_query, query, searched_at FROM search_history", listOf("hold on", "Hold On", "5"))
            assertRows(
                db,
                "SELECT song_id, provider_id, external_id, confidence, matcher_version, matched_at FROM song_match",
                listOf("s1", "beta", "b1", "0.9", "1", "1000"),
            )
            assertEquals(0, count(db, "queue_item"))
            assertEquals(0, count(db, "playback_state"))
            insertQueue(db)
            assertEquals(1, count(db, "queue_item"))
            assertEquals(1, count(db, "playback_state"))
        }
    }

    @Test
    fun migration1To3ChainedKeepsEveryRowAndValidates() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL("INSERT INTO song_identity (song_id, provider_id, external_id) VALUES ('s1', 'youtube', 'abc')")
            execSQL("INSERT INTO search_history (normalized_query, query, searched_at) VALUES ('q', 'Q', 7)")
            close()
        }

        helper.runMigrationsAndValidate(TEST_DB, 3, true, *OpenTuneMigrations.ALL).use { db ->
            assertRows(db, "SELECT song_id, provider_id, external_id FROM song_identity", listOf("s1", "youtube", "abc"))
            assertRows(db, "SELECT normalized_query, query, searched_at FROM search_history", listOf("q", "Q", "7"))
            assertEquals(0, count(db, "song_match"))
            assertEquals(0, count(db, "queue_item"))
            insertQueue(db)
        }
    }

    @Test
    fun migration3To4KeepsEveryRowAndAddsAnEmptyLibrary() {
        helper.createDatabase(TEST_DB, 3).apply {
            insertIdentityAndSearch(this)
            insertMatch(this)
            insertQueue(this)
            close()
        }

        helper.runMigrationsAndValidate(TEST_DB, 4, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            assertEquals(1, count(db, "song_match"))
            assertRows(db, "SELECT position, song_id, song_uri, title FROM queue_item", listOf("0", "s1", "opentune://song/s1?ref=youtube/abc", "T"))
            assertRows(db, "SELECT queue_length, current_song_id, repeat_mode, saved_at FROM playback_state", listOf("1", "s1", "OFF", "1"))
            assertEmptyLibraryThatWorks(db)
        }
    }

    @Test
    fun migration2To4KeepsEveryRow() {
        helper.createDatabase(TEST_DB, 2).apply {
            insertIdentityAndSearch(this)
            insertMatch(this)
            close()
        }

        helper.runMigrationsAndValidate(TEST_DB, 4, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            assertRows(
                db,
                "SELECT song_id, provider_id, external_id, confidence, matcher_version, matched_at FROM song_match",
                listOf("s1", "beta", "b1", "0.9", "1", "1000"),
            )
            assertEquals(0, count(db, "queue_item"))
            assertEmptyLibraryThatWorks(db)
        }
    }

    @Test
    fun migration1To4KeepsEveryRow() {
        helper.createDatabase(TEST_DB, 1).apply {
            insertIdentityAndSearch(this)
            close()
        }

        helper.runMigrationsAndValidate(TEST_DB, 4, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            assertEquals(0, count(db, "song_match"))
            assertEmptyLibraryThatWorks(db)
        }
    }

    @Test
    fun migration4To5KeepsTheLibraryAndAddsEmptyLyrics() {
        helper.createDatabase(TEST_DB, 4).apply {
            insertIdentityAndSearch(this)
            insertMatch(this)
            insertQueue(this)
            execSQL("INSERT INTO song (song_id, title, updated_at) VALUES ('s1', 'Hold On', 1)")
            execSQL("INSERT INTO favourite (song_id, added_at) VALUES ('s1', 3)")
            execSQL("INSERT INTO play_history (song_id, last_played_at, play_count) VALUES ('s1', 4, 2)")
            execSQL("INSERT INTO playlist (playlist_id, name, created_at, updated_at) VALUES ('p1', 'Late', 1, 1)")
            execSQL("INSERT INTO playlist_song (playlist_id, song_id, position, added_at) VALUES ('p1', 's1', 0, 1)")
            close()
        }

        helper.runMigrationsAndValidate(TEST_DB, 5, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            listOf("song_match", "queue_item", "playback_state", "song", "playlist", "playlist_song").forEach { assertEquals(it, 1, count(db, it)) }
            assertRows(db, "SELECT song_id, added_at FROM favourite", listOf("s1", "3"))
            assertRows(db, "SELECT song_id, last_played_at, play_count FROM play_history", listOf("s1", "4", "2"))
            assertEmptyLyricsThatWork(db)
        }
    }

    @Test
    fun migration1To5KeepsEveryRow() {
        helper.createDatabase(TEST_DB, 1).apply {
            insertIdentityAndSearch(this)
            close()
        }

        helper.runMigrationsAndValidate(TEST_DB, 5, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            assertEmptyLibraryThatWorks(db)
            assertEmptyLyricsThatWork(db)
        }
    }

    @Test
    fun migration5To6KeepsTheLibraryAndAddsEmptyDownloadsAndImports() {
        helper.createDatabase(TEST_DB, 5).use { db ->
            insertIdentityAndSearch(db)
            insertQueue(db)
            db.execSQL("INSERT INTO song (song_id, title, updated_at) VALUES ('s1', 'Hold On', 1)")
            db.execSQL("INSERT INTO favourite (song_id, added_at) VALUES ('s1', 7)")
            db.execSQL("INSERT INTO lyrics_offset (song_id, provider_id, offset_ms) VALUES ('s1', 'lrclib', 300)")
        }
        helper.runMigrationsAndValidate(TEST_DB, 6, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            assertRows(db, "SELECT song_id, added_at FROM favourite", listOf("s1", "7"))
            assertRows(db, "SELECT offset_ms FROM lyrics_offset", listOf("300"))
            assertEquals(1, count(db, "queue_item"))
            assertEmptyDownloadsThatWork(db)
        }
    }

    @Test
    fun migration1To6KeepsEveryRow() {
        helper.createDatabase(TEST_DB, 1).use(::insertIdentityAndSearch)
        helper.runMigrationsAndValidate(TEST_DB, 6, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            db.execSQL("INSERT INTO song (song_id, title, updated_at) VALUES ('s1', 'Hold On', 1)")
            assertEmptyDownloadsThatWork(db)
        }
    }

    private fun assertEmptyDownloadsThatWork(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        listOf("download", "download_owner", "playlist_import", "playlist_import_song").forEach { assertEquals(it, 0, count(db, it)) }
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("INSERT INTO download (song_id, provider_id, external_id, state, requested_at) VALUES ('s1', 'p', 'e', 'WAITING', 1)")
        db.execSQL("INSERT INTO download_owner (owner, song_id) VALUES ('song', 's1')")
        db.execSQL("DELETE FROM download")
        assertEquals("the reasons go with it", 0, count(db, "download_owner"))
        db.execSQL("INSERT INTO playlist_import (import_id, name, created_at) VALUES ('i1', 'Late', 1)")
        db.execSQL("INSERT INTO playlist_import_song (import_id, position, title, artist, state) VALUES ('i1', 0, 'T', 'A', 'WAITING')")
        db.execSQL("DELETE FROM playlist_import")
        assertEquals(0, count(db, "playlist_import_song"))
    }

    private fun assertEmptyLyricsThatWork(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        assertEquals(0, count(db, "lyrics"))
        assertEquals(0, count(db, "lyrics_offset"))
        db.execSQL("INSERT INTO lyrics (song_id, provider_id, outcome, format, text, fetched_at) VALUES ('s1', 'lrclib', 'WORDS', 'LRC', 'x', 1)")
        db.execSQL("INSERT INTO lyrics_offset (song_id, provider_id, offset_ms) VALUES ('s1', 'lrclib', -200)")
        assertEquals(1, count(db, "lyrics"))
    }

    private fun insertIdentityAndSearch(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("INSERT INTO song_identity (song_id, provider_id, external_id) VALUES ('s1', 'youtube', 'abc')")
        db.execSQL("INSERT INTO search_history (normalized_query, query, searched_at) VALUES ('hold on', 'Hold On', 5)")
    }

    private fun assertIdentityAndSearch(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        assertRows(db, "SELECT song_id, provider_id, external_id FROM song_identity", listOf("s1", "youtube", "abc"))
        assertRows(db, "SELECT normalized_query, query, searched_at FROM search_history", listOf("hold on", "Hold On", "5"))
    }

    private fun insertMatch(db: androidx.sqlite.db.SupportSQLiteDatabase) = db.execSQL(
        "INSERT INTO song_match (song_id, provider_id, external_id, confidence, matcher_version, matched_at) " +
            "VALUES ('s1', 'beta', 'b1', 0.9, 1, 1000)",
    )

    private fun assertEmptyLibraryThatWorks(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        listOf("song", "favourite", "play_history", "playlist", "playlist_song").forEach { assertEquals(it, 0, count(db, it)) }
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("INSERT INTO song (song_id, title, updated_at) VALUES ('s1', 'Hold On', 1)")
        db.execSQL("INSERT INTO favourite (song_id, added_at) VALUES ('s1', 1)")
        db.execSQL("INSERT INTO play_history (song_id, last_played_at, play_count) VALUES ('s1', 1, 2)")
        db.execSQL("INSERT INTO playlist (playlist_id, name, created_at, updated_at) VALUES ('p1', 'Late', 1, 1)")
        db.execSQL("INSERT INTO playlist_song (playlist_id, song_id, position, added_at) VALUES ('p1', 's1', 0, 1)")
        db.execSQL("DELETE FROM playlist")
        assertEquals("a playlist's songs go with it", 0, count(db, "playlist_song"))
        assertEquals(1, count(db, "song"))
    }

    private fun insertQueue(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO queue_item (position, song_id, song_uri, title, artist, album, artwork_url, duration_ms, shuffle_position) " +
                "VALUES (0, 's1', 'opentune://song/s1?ref=youtube/abc', 'T', NULL, NULL, NULL, NULL, NULL)",
        )
        db.execSQL(
            "INSERT INTO playback_state (id, format_version, queue_length, current_index, current_song_id, position_ms, " +
                "shuffle_enabled, repeat_mode, saved_at) VALUES (0, 1, 1, 0, 's1', 0, 0, 'OFF', 1)",
        )
    }

    private fun assertRows(db: androidx.sqlite.db.SupportSQLiteDatabase, sql: String, expected: List<String>) {
        db.query(sql).use { cursor ->
            assertEquals(1, cursor.count)
            assertTrue(cursor.moveToFirst())
            assertEquals(expected, (0 until cursor.columnCount).map { cursor.getString(it) })
        }
    }

    private fun count(db: androidx.sqlite.db.SupportSQLiteDatabase, table: String): Int =
        db.query("SELECT COUNT(*) FROM $table").use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getInt(0)
        }

    @Test
    fun latestVersionOpensWithAllMigrations() {
        helper.createDatabase(TEST_DB, 1).close()

        Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            OpenTuneDatabase::class.java,
            TEST_DB,
        ).addMigrations(*OpenTuneMigrations.ALL).build().apply {
            openHelper.writableDatabase.close()
            close()
        }
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
    }
}
