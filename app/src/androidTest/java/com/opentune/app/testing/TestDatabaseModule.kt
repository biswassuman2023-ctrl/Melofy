package com.opentune.app.testing

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.data.di.DatabaseModule
import com.opentune.app.data.local.dao.LyricsDao
import com.opentune.app.data.local.dao.PlaybackQueueDao
import com.opentune.app.data.local.dao.SearchHistoryDao
import com.opentune.app.data.local.dao.SongIdentityDao
import com.opentune.app.data.local.dao.SongMatchDao
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.db.OpenTuneMigrations
import com.opentune.app.data.sync.SyncTriggers
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/**
 * Test-only replacement for [DatabaseModule]: a fresh in-memory database for every test (Hilt
 * builds new singletons per test), so a queue saved by one test can never be restored in the next.
 * Within a test it outlives service restarts, like the real file does.
 *
 * Exception (3H): when the instrumentation argument [PROCESS_DEATH_ARGUMENT] is given, a real
 * file ([PROCESS_DEATH_FILE]) is used, so `ProcessDeathRestoreTest` can find its save in a new
 * process. Hilt can't uninstall a `@TestInstallIn` module for one test (`@UninstallModules`
 * accepts only `@InstallIn` modules; checked at compile time), hence the argument.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseModule::class])
object TestDatabaseModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): OpenTuneDatabase =
        if (InstrumentationRegistry.getArguments().getString(PROCESS_DEATH_ARGUMENT) != null) {
            Room.databaseBuilder(context, OpenTuneDatabase::class.java, PROCESS_DEATH_FILE)
                .addMigrations(*OpenTuneMigrations.ALL)
                .addCallback(SyncTriggers)
                .build()
        } else {
            Room.inMemoryDatabaseBuilder(context, OpenTuneDatabase::class.java).addCallback(SyncTriggers).build()
        }

    const val PROCESS_DEATH_ARGUMENT = "melofyProcessDeath"
    const val PROCESS_DEATH_FILE = "opentune-process-death-test.db"

    @Provides
    fun songIdentityDao(database: OpenTuneDatabase): SongIdentityDao = database.songIdentityDao()

    @Provides
    fun searchHistoryDao(database: OpenTuneDatabase): SearchHistoryDao = database.searchHistoryDao()

    @Provides
    fun songMatchDao(database: OpenTuneDatabase): SongMatchDao = database.songMatchDao()

    @Provides
    fun playbackQueueDao(database: OpenTuneDatabase): PlaybackQueueDao = database.playbackQueueDao()

    @Provides
    fun lyricsDao(database: OpenTuneDatabase): LyricsDao = database.lyricsDao()
}
