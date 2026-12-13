package com.opentune.app.testing

import com.opentune.app.playback.controller.PlaybackController
import com.opentune.app.playback.di.PlaybackControllerModule
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/**
 * Gives the screens a player that never starts the playback service, so opening the app in a test
 * can't disturb the playback tests. Those ask for the real `MediaPlaybackController` by name.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [PlaybackControllerModule::class])
object FakePlayerTestModule {

    @Provides
    @Singleton
    fun fakePlayer(): FakePlaybackController = FakePlaybackController()

    @Provides
    fun player(fake: FakePlaybackController): PlaybackController = fake
}
