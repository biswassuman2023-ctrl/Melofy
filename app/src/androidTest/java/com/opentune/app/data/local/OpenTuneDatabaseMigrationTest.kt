package com.opentune.app.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.db.OpenTuneMigrations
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
