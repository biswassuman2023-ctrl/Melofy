package com.opentune.app.data.di

import android.content.Context
import com.opentune.app.data.backup.LibraryBackupFiles
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File

/** Where the library's backup is. `res/xml/backup_rules.xml` and `data_extraction_rules.xml` name the same file. */
@Module
@InstallIn(SingletonComponent::class)
object LibraryBackupModule {

    @Provides
    fun provideLibraryBackupFiles(@ApplicationContext context: Context) = LibraryBackupFiles(
        library = File(context.filesDir, "backup/library.json"),
        marker = File(context.noBackupFilesDir, "library-restore-checked"),
    )
}
