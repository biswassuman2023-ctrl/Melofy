package com.opentune.app.testing

import com.opentune.app.data.di.BrowseModule
import com.opentune.app.domain.repository.BrowseRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/** Home's and Explore's catalogue sections come from a fake, so no device test browses a catalogue. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [BrowseModule::class])
object FakeBrowseTestModule {

    @Provides
    @Singleton
    fun fakeBrowse(): FakeBrowse = FakeBrowse()

    @Provides
    fun browse(fake: FakeBrowse): BrowseRepository = fake
}
