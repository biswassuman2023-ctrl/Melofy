package com.opentune.app.provider.lyrics

import android.content.Context
import com.opentune.app.provider.api.LyricsProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/** Registers the two approved lyrics sources. Without this module Melofy has no lyrics at all. */
@Module
@InstallIn(SingletonComponent::class)
abstract class LyricsProvidersModule {

    @Binds
    @IntoSet
    abstract fun bindUnison(provider: UnisonProvider): LyricsProvider

    @Binds
    @IntoSet
    abstract fun bindLrcLib(provider: LrcLibProvider): LyricsProvider

    companion object {
        @Provides
        @LyricsUserAgent
        fun provideUserAgent(@ApplicationContext context: Context): String {
            val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
            return "Melofy v${version ?: "0"} (https://github.com/biswassuman2023-ctrl/Melofy)"
        }
    }
}
