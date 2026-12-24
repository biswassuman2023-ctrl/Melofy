package com.opentune.app.playback.di

import com.opentune.app.playback.output.AudioOutput
import com.opentune.app.playback.output.MediaVolume
import com.opentune.app.playback.output.SystemAudioOutput
import com.opentune.app.playback.output.SystemMediaVolume
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Where sound plays, read from Android; Phase 4 tests use a fake instead. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AudioOutputModule {
    @Binds
    abstract fun bindAudioOutput(impl: SystemAudioOutput): AudioOutput

    @Binds
    abstract fun bindMediaVolume(impl: SystemMediaVolume): MediaVolume
}
