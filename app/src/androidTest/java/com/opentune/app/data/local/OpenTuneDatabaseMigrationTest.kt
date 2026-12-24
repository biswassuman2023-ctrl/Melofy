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

    @Test
    fun migration6To7KeepsImportsAndTheLibraryAndMakesRoomForLinks() {
        helper.createDatabase(TEST_DB, 6).use { db ->
            insertIdentityAndSearch(db)
            db.execSQL("INSERT INTO song (song_id, title, updated_at) VALUES ('s1', 'Hold On', 1)")
            db.execSQL("INSERT INTO favourite (song_id, added_at) VALUES ('s1', 4)")
            db.execSQL("INSERT INTO playlist (playlist_id, name, created_at, updated_at) VALUES ('p1', 'Late', 1, 1)")
            db.execSQL("INSERT INTO playlist_song (playlist_id, song_id, position, added_at) VALUES ('p1', 's1', 0, 1)")
            db.execSQL("INSERT INTO playlist_import (import_id, name, playlist_id, created_at) VALUES ('i1', 'From a file', 'p1', 9)")
            db.execSQL("INSERT INTO playlist_import_song (import_id, position, title, artist, album, state) VALUES ('i1', 0, 'T', 'A', NULL, 'NOT_FOUND')")
        }
        helper.runMigrationsAndValidate(TEST_DB, 7, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            assertRows(db, "SELECT song_id, added_at FROM favourite", listOf("s1", "4"))
            assertRows(db, "SELECT playlist_id, song_id, position FROM playlist_song", listOf("p1", "s1", "0"))
            assertRows(db, "SELECT import_id, name, playlist_id, created_at FROM playlist_import WHERE source IS NULL", listOf("i1", "From a file", "p1", "9"))
            assertRows(db, "SELECT position, title, artist, state FROM playlist_import_song WHERE external_id IS NULL", listOf("0", "T", "A", "NOT_FOUND"))
            assertLinksWork(db)
        }
    }

    @Test
    fun migration1To7KeepsEveryRow() {
        helper.createDatabase(TEST_DB, 1).use(::insertIdentityAndSearch)
        helper.runMigrationsAndValidate(TEST_DB, 7, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            assertLinksWork(db)
        }
    }

    @Test
    fun migration7To8KeepsEveryImportAndSaysHowFarOldOnesGot() {
        helper.createDatabase(TEST_DB, 7).use { db ->
            insertIdentityAndSearch(db)
            db.execSQL("INSERT INTO playlist (playlist_id, name, created_at, updated_at) VALUES ('p1', 'Late', 1, 1)")
            db.execSQL("INSERT INTO playlist_import (import_id, name, playlist_id, created_at) VALUES ('begun', 'Late', 'p1', 9)")
            db.execSQL("INSERT INTO playlist_import (import_id, name, created_at) VALUES ('new', 'Untouched', 9)")
            db.execSQL("INSERT INTO playlist_import (import_id, name, created_at, source, source_id, stage, next_page) VALUES ('link', 'Linked', 9, 'youtube', 'PL1', 'READING', 'N')")
            listOf("begun" to "ADDED", "new" to "WAITING", "link" to "UNAVAILABLE").forEach { (id, state) ->
                db.execSQL("INSERT INTO playlist_import_song (import_id, position, title, artist, state) VALUES ('$id', 0, 'T', 'A', '$state')")
            }
        }
        helper.runMigrationsAndValidate(TEST_DB, 8, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            assertRows(db, "SELECT stage, playlist_id FROM playlist_import WHERE import_id = 'begun'", listOf("DONE", "p1"))
            assertRows(db, "SELECT stage, name FROM playlist_import WHERE import_id = 'new'", listOf("READ", "Untouched"))
            assertRows(db, "SELECT stage, next_page, source_id FROM playlist_import WHERE import_id = 'link'", listOf("READING", "N", "PL1"))
            assertRows(db, "SELECT state, picked FROM playlist_import_song WHERE import_id = 'begun' AND found IS NULL AND choices IS NULL", listOf("ADDED", "1"))
            assertRows(db, "SELECT state, picked FROM playlist_import_song WHERE import_id = 'link'", listOf("UNAVAILABLE", "1"))
            assertLinksWork(db)
        }
    }

    @Test
    fun migration1To8KeepsEveryRow() {
        helper.createDatabase(TEST_DB, 1).use(::insertIdentityAndSearch)
        helper.runMigrationsAndValidate(TEST_DB, 8, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            assertLinksWork(db)
        }
    }

    private fun assertLinksWork(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL(
            "INSERT INTO playlist_import (import_id, name, created_at, source, source_id, owner, artwork_url, total, next_page, stage) " +
                "VALUES ('i2', 'Linked', 1, 'youtube', 'PL1', 'Mere', NULL, 200, 'NEXT', 'READING')",
        )
        db.execSQL(
            "INSERT INTO playlist_import_song (import_id, position, title, artist, state, external_id, artwork_url, duration_ms) " +
                "VALUES ('i2', 0, 'T', 'A', 'WAITING', 'v1', NULL, 1000)",
        )
        db.execSQL("DELETE FROM playlist_import WHERE import_id = 'i2'")
        assertEquals(0, db.query("SELECT COUNT(*) FROM playlist_import_song WHERE import_id = 'i2'").use { it.moveToFirst(); it.getInt(0) })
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

    private fun assertRows(db: androidx.sqlite.db.SupportSQLiteDatabase, sql: String, expected: List<String?>) {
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
    fun migration8To9KeepsTheLibraryAndNotesChangesFromThenOn() {
        helper.createDatabase(TEST_DB, 8).use { db ->
            db.execSQL("INSERT INTO song_identity (song_id, provider_id, external_id) VALUES ('s1', 'youtube', 'a'), ('s2', 'youtube', 'b')")
            db.execSQL("INSERT INTO song (song_id, title, updated_at) VALUES ('s1', 'Hold On', 1), ('s2', 'Hollow', 1)")
            db.execSQL("INSERT INTO favourite (song_id, added_at) VALUES ('s1', 5)")
            db.execSQL("INSERT INTO play_history (song_id, last_played_at, play_count) VALUES ('s2', 7, 3)")
            db.execSQL("INSERT INTO playlist (playlist_id, name, created_at, updated_at) VALUES ('p1', 'Late', 1, 2)")
            db.execSQL("INSERT INTO playlist_song (playlist_id, song_id, position, added_at) VALUES ('p1', 's2', 0, 3), ('p1', 's1', 1, 4)")
        }
        helper.runMigrationsAndValidate(TEST_DB, 9, true, *OpenTuneMigrations.ALL).close()
        Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, OpenTuneDatabase::class.java, TEST_DB)
            .addMigrations(*OpenTuneMigrations.ALL).addCallback(com.opentune.app.data.sync.SyncTriggers).build().apply {
                val db = openHelper.writableDatabase
                assertRows(db, "SELECT song_id, added_at FROM favourite", listOf("s1", "5"))
                assertRows(db, "SELECT song_id, last_played_at, play_count FROM play_history", listOf("s2", "7", "3"))
                assertRows(db, "SELECT playlist_id, name, created_at, updated_at FROM playlist", listOf("p1", "Late", "1", "2"))
                assertRows(db, "SELECT group_concat(song_id || position || added_at) FROM (SELECT * FROM playlist_song ORDER BY position)", listOf("s203,s114"))
                assertRows(db, "SELECT owner, turn, applying, length(phone) FROM sync_state", listOf(null, "0", "0", "36"))
                db.execSQL("DELETE FROM favourite")
                assertEquals("nobody's library notes nothing", 0, count(db, "sync_change"))
                db.execSQL("INSERT INTO sync_account (owner, applied_rev, pulled_rev, needs_merge, last_stamp, same_name) VALUES ('me', 0, 0, 0, 0, 0)")
                db.execSQL("UPDATE sync_state SET owner = 'me'")
                db.execSQL("INSERT INTO favourite (song_id, added_at) VALUES ('s2', 9)")
                assertRows(db, "SELECT kind, song_id FROM sync_change", listOf("favourite", "s2"))
                close()
            }
    }

    @Test
    fun migration1To9KeepsEveryRow() {
        helper.createDatabase(TEST_DB, 1).use(::insertIdentityAndSearch)
        helper.runMigrationsAndValidate(TEST_DB, 9, true, *OpenTuneMigrations.ALL).use(::assertIdentityAndSearch)
    }

    @Test
    fun migration9To10KeepsEveryRowAndTurnsNothingOn() {
        helper.createDatabase(TEST_DB, 9).use { db ->
            insertIdentityAndSearch(db)
            db.execSQL("INSERT INTO song (song_id, title, updated_at) VALUES ('s1', 'T', 1)")
            db.execSQL("INSERT INTO play_history (song_id, last_played_at, play_count) VALUES ('s1', 7, 3)")
            db.execSQL("INSERT INTO sync_state (id, owner, phone, turn, applying) VALUES (0, 'me', 'phone', 4, 0)")
            db.execSQL("INSERT INTO sync_account (owner, email, applied_rev, pulled_rev, needs_merge, last_stamp, same_name) VALUES ('me', 'm@melofy.test', 5, 6, 0, 8, 0)")
            db.execSQL("INSERT INTO sync_change (owner, kind, playlist_id, song_id, changed_at, base_rev, is_first) VALUES ('me', 'favourite', '', 's1', 9, 5, 0)")
        }
        helper.runMigrationsAndValidate(TEST_DB, 10, true, *OpenTuneMigrations.ALL).use { db ->
            assertIdentityAndSearch(db)
            assertRows(db, "SELECT song_id, last_played_at, play_count FROM play_history", listOf("s1", "7", "3"))
            assertRows(db, "SELECT owner, phone, turn FROM sync_state", listOf("me", "phone", "4"))
            assertRows(db, "SELECT email, applied_rev, pulled_rev, last_stamp, settings_on, history_on, history_rev FROM sync_account", listOf("m@melofy.test", "5", "6", "8", "0", "0", null))
            assertRows(db, "SELECT kind, song_id, changed_at FROM sync_change", listOf("favourite", "s1", "9"))
        }
    }

    @Test
    fun migration1To10KeepsEveryRow() {
        helper.createDatabase(TEST_DB, 1).use(::insertIdentityAndSearch)
        helper.runMigrationsAndValidate(TEST_DB, 10, true, *OpenTuneMigrations.ALL).use(::assertIdentityAndSearch)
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
