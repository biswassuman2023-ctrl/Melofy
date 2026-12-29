package com.opentune.app.testing

import com.opentune.app.data.di.UpdateModule
import com.opentune.app.domain.repository.AppUpdateRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/** Melofy's own updates come from a fake, so no device test asks GitHub or installs anything. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [UpdateModule::class])
object FakeUpdateTestModule {

    @Provides
    @Singleton
    fun fakeUpdates(): FakeAppUpdates = FakeAppUpdates()

    @Provides
    fun updates(fake: FakeAppUpdates): AppUpdateRepository = fake
}
