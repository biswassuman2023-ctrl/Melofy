package com.opentune.app.testing

import com.opentune.app.data.di.DiscoveryModule
import com.opentune.app.domain.repository.DiscoveryRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/** Home's songs to discover come from a fake, so no device test asks a catalogue for them. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DiscoveryModule::class])
object FakeDiscoveryTestModule {

    @Provides
    @Singleton
    fun fakeDiscovery(): FakeDiscovery = FakeDiscovery()

    @Provides
    fun discovery(fake: FakeDiscovery): DiscoveryRepository = fake
}
