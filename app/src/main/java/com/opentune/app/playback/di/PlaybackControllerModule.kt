package com.opentune.app.playback.di

import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.controller.PlaybackController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The UI-facing [PlaybackController]; Phase 4 tests use a fake instead. */
@Module
@InstallIn(SingletonComponent::class)
abstract class PlaybackControllerModule {
    @Binds
    abstract fun bindPlaybackController(impl: MediaPlaybackController): PlaybackController
}
