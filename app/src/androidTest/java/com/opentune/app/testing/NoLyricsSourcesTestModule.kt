package com.opentune.app.testing

import com.opentune.app.provider.lyrics.LyricsProvidersModule
import dagger.Module
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn

/**
 * Test-only replacement for [LyricsProvidersModule]: it registers no source, so no device test can
 * ask LRCLIB or Unison for anything. Tests that need lyrics bring their own source.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [LyricsProvidersModule::class])
object NoLyricsSourcesTestModule
