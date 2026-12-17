package com.opentune.app.playback.di

import com.opentune.app.playback.source.ChosenStreamQuality
import com.opentune.app.playback.source.StreamQuality
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The quality each song is opened in: the user's choice for the connection (Phase 7). */
@Module
@InstallIn(SingletonComponent::class)
abstract class StreamQualityModule {
    @Binds
    abstract fun bindStreamQuality(impl: ChosenStreamQuality): StreamQuality
}
