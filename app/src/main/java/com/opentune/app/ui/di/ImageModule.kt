package com.opentune.app.ui.di

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.serviceLoaderEnabled
import com.opentune.app.ui.light.CoverLightLoader
import com.opentune.app.ui.light.CoverLightSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import okhttp3.Call
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object ImageModule {

    @Provides
    @Singleton
    fun provideImageLoader(@ApplicationContext context: Context): ImageLoader =
        createImageLoader(context, OkHttpClient())
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CoverLightModule {
    @Binds
    abstract fun bindCoverLightSource(loader: CoverLightLoader): CoverLightSource
}

/** Loads covers over [calls], keeping a few in memory and more on disk. */
internal fun createImageLoader(context: Context, calls: Call.Factory): ImageLoader =
    ImageLoader.Builder(context)
        .serviceLoaderEnabled(false) // Only what is named here is used.
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { calls })) }
        .memoryCache { MemoryCache.Builder().maxSizeBytes(MEMORY_BYTES).build() }
        .diskCache {
            DiskCache.Builder().directory(context.cacheDir.resolve("covers")).maxSizeBytes(DISK_BYTES).build()
        }
        .crossfade(CROSSFADE_MILLIS)
        .build()

private const val MEMORY_BYTES = 25L * 1024 * 1024
private const val DISK_BYTES = 64L * 1024 * 1024
private const val CROSSFADE_MILLIS = 200
