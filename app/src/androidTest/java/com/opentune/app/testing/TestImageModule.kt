package com.opentune.app.testing

import android.content.Context
import coil3.ImageLoader
import coil3.serviceLoaderEnabled
import com.opentune.app.ui.di.ImageModule
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/** An image loader with nothing to download with, so no test fetches a cover. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [ImageModule::class])
object TestImageModule {

    @Provides
    @Singleton
    fun provideImageLoader(@ApplicationContext context: Context): ImageLoader =
        ImageLoader.Builder(context).serviceLoaderEnabled(false).build()
}
