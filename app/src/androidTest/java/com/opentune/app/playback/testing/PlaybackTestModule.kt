package com.opentune.app.playback.testing

import androidx.media3.datasource.DataSource
import com.opentune.app.playback.di.ForegroundServiceTimeout
import com.opentune.app.playback.di.PlaybackModule
import com.opentune.app.playback.source.StreamUpstream
import com.opentune.app.provider.api.PlaybackProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import dagger.multibindings.IntoSet
import javax.inject.Singleton

/**
 * Test-only replacement for [PlaybackModule]: streams come from [FakeHttpUpstream] (no network)
 * and the service leaves the foreground [TEST_FOREGROUND_TIMEOUT_MS] after a pause.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [PlaybackModule::class])
object PlaybackTestModule {
    const val TEST_FOREGROUND_TIMEOUT_MS = 3_000L

    @Provides
    @Singleton
    fun fakeUpstream(): FakeHttpUpstream = FakeHttpUpstream()

    @Provides
    @StreamUpstream
    fun streamUpstream(fake: FakeHttpUpstream): DataSource.Factory = fake

    @Provides
    @ForegroundServiceTimeout
    fun foregroundServiceTimeoutMs(): Long = TEST_FOREGROUND_TIMEOUT_MS
}

/** Registers the [ScriptedPlaybackProvider] as the only playback provider in Hilt tests. */
@Module
@InstallIn(SingletonComponent::class)
object ScriptedProviderTestModule {
    @Provides
    @Singleton
    fun scriptedProvider(): ScriptedPlaybackProvider = ScriptedPlaybackProvider()

    @Provides
    @IntoSet
    fun asPlaybackProvider(provider: ScriptedPlaybackProvider): PlaybackProvider = provider
}
