package com.opentune.app.testing

import android.content.Context
import com.opentune.app.data.backup.LibraryBackupFiles
import com.opentune.app.data.di.LibraryBackupModule
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import java.util.UUID
import javax.inject.Singleton

/** Gives every test a backup folder of its own, so no test restores what another one saved. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [LibraryBackupModule::class])
object TestLibraryBackupModule {

    @Provides
    @Singleton
    fun libraryBackupFiles(@ApplicationContext context: Context): LibraryBackupFiles =
        File(context.cacheDir, "test-library/${UUID.randomUUID()}").let { LibraryBackupFiles(File(it, "library.json"), File(it, "checked")) }
}
