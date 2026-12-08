package com.opentune.app.playback.di

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.session.MediaSessionService
import com.opentune.app.playback.source.StreamUpstream
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PlaybackModule {

    /** Media3's built-in HTTP source for resolved stream URLs (no extra HTTP library). */
    @OptIn(UnstableApi::class)
    @Provides
    @Singleton
    @StreamUpstream
    fun provideStreamUpstream(): DataSource.Factory = DefaultHttpDataSource.Factory()
        .setConnectTimeoutMs(STREAM_CONNECT_TIMEOUT_MS)
        .setReadTimeoutMs(STREAM_READ_TIMEOUT_MS)

    /** Media3's default (which is also its maximum): 10 minutes. */
    @OptIn(UnstableApi::class)
    @Provides
    @ForegroundServiceTimeout
    fun provideForegroundServiceTimeoutMs(): Long = MediaSessionService.DEFAULT_FOREGROUND_SERVICE_TIMEOUT_MS

    private const val STREAM_CONNECT_TIMEOUT_MS = 10_000
    private const val STREAM_READ_TIMEOUT_MS = 15_000
}
