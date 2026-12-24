package com.opentune.app.testing

import com.opentune.app.data.account.AccountTokens
import com.opentune.app.data.account.Reply
import com.opentune.app.data.di.AccountModule
import com.opentune.app.data.sync.CloudLibrary
import com.opentune.app.data.sync.FakeCloud
import com.opentune.app.data.sync.SyncPlanner
import com.opentune.app.domain.repository.AccountRepository
import com.opentune.app.ui.di.AccountUiModule
import com.opentune.app.ui.feature.account.GoogleSignIn
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/** No device test signs in anywhere: there are no accounts until a test says so. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AccountModule::class, AccountUiModule::class])
internal object FakeAccountTestModule {

    @Provides @Singleton fun accounts() = FakeAccounts()
    @Provides fun repository(fake: FakeAccounts): AccountRepository = fake
    @Provides fun tokens(): AccountTokens = AccountTokens { owner, _ -> Reply.Given(owner) }
    @Provides fun planner(): SyncPlanner = SyncPlanner { }
    @Provides @Singleton fun server() = FakeCloud()
    @Provides fun cloud(fake: FakeCloud): CloudLibrary = fake
    @Provides @Singleton fun google() = FakeGoogleSignIn()
    @Provides fun signIn(fake: FakeGoogleSignIn): GoogleSignIn = fake
}
