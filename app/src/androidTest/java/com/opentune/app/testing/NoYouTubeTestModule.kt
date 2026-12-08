package com.opentune.app.testing

import com.opentune.app.provider.youtube.YouTubeModule
import dagger.Module
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn

/**
 * Test-only replacement for [YouTubeModule]: it contributes nothing, so instrumented tests never
 * register YouTube and never make live requests (CLAUDE.md §11). The provider sets stay legal
 * through `ProviderModule`'s `@Multibinds`.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [YouTubeModule::class])
object NoYouTubeTestModule
