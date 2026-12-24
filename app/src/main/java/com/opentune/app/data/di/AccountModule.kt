package com.opentune.app.data.di

import android.content.Context
import com.opentune.app.BuildConfig
import com.opentune.app.core.config.AccountConfig
import com.opentune.app.data.account.AccountSessionFile
import com.opentune.app.data.account.AccountTokens
import com.opentune.app.data.account.SupabaseAccountRepository
import com.opentune.app.data.sync.CloudLibrary
import com.opentune.app.data.sync.JobSyncPlanner
import com.opentune.app.data.sync.SupabaseLibrary
import com.opentune.app.data.sync.SyncPlanner
import com.opentune.app.domain.repository.AccountRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File

/** The Melofy account (CLAUDE.md §7.21) and the library in it (§7.22). Device tests replace all of it. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AccountModule {

    @Binds
    abstract fun bindAccounts(accounts: SupabaseAccountRepository): AccountRepository

    @Binds
    abstract fun bindTokens(accounts: SupabaseAccountRepository): AccountTokens

    @Binds
    abstract fun bindCloud(cloud: SupabaseLibrary): CloudLibrary

    @Binds
    abstract fun bindPlanner(planner: JobSyncPlanner): SyncPlanner

    companion object {
        @Provides
        fun provideConfig(): AccountConfig = AccountConfig(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY, BuildConfig.GOOGLE_WEB_CLIENT_ID)

        /** Android never backs this folder up. */
        @Provides
        @AccountSessionFile
        fun provideSessionFile(@ApplicationContext context: Context): File = File(context.noBackupFilesDir, "melofy-account")
    }
}
