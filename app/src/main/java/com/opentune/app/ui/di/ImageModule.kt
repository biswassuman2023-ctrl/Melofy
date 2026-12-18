package com.opentune.app.ui.di

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ImageResult
import coil3.request.crossfade
import coil3.serviceLoaderEnabled
import com.opentune.app.domain.repository.CoverAddresses
import com.opentune.app.domain.repository.CoverKeeper
import com.opentune.app.ui.light.CoilCoverKeeper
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
    fun provideImageLoader(@ApplicationContext context: Context, covers: CoverAddresses): ImageLoader =
        createImageLoader(context, OkHttpClient(), covers)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CoverLightModule {
    @Binds
    abstract fun bindCoverLightSource(loader: CoverLightLoader): CoverLightSource

    @Binds
    abstract fun bindCoverKeeper(keeper: CoilCoverKeeper): CoverKeeper
}

/**
 * Loads covers over [calls], keeping a few in memory and more on disk. A cover that [covers] has to
 * sign is kept under its own unsigned address, so it is found again whatever the signature, and
 * also while its server can't be reached.
 */
internal fun createImageLoader(context: Context, calls: Call.Factory, covers: CoverAddresses = AsTheyAre): ImageLoader =
    ImageLoader.Builder(context)
        .serviceLoaderEnabled(false) // Only what is named here is used.
        .components {
            add(SigningInterceptor(covers))
            add(OkHttpNetworkFetcherFactory(callFactory = { calls }))
        }
        .memoryCache { MemoryCache.Builder().maxSizeBytes(MEMORY_BYTES).build() }
        .diskCache {
            DiskCache.Builder().directory(context.cacheDir.resolve("covers")).maxSizeBytes(DISK_BYTES).build()
        }
        .crossfade(CROSSFADE_MILLIS)
        .build()

private class SigningInterceptor(private val covers: CoverAddresses) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        val address = covers.resolve(url)
        if (address == url) return chain.proceed()
        val request = chain.request.newBuilder().data(address ?: NOWHERE).memoryCacheKey(url).diskCacheKey(url)
        // With nowhere to ask, what was kept may still be shown.
        if (address == null) request.networkCachePolicy(CachePolicy.DISABLED)
        return chain.withRequest(request.build()).proceed()
    }
}

private val AsTheyAre = object : CoverAddresses {
    override suspend fun resolve(url: String): String = url
}

private const val NOWHERE = "https://cover.invalid/"
private const val MEMORY_BYTES = 25L * 1024 * 1024
private const val DISK_BYTES = 64L * 1024 * 1024
private const val CROSSFADE_MILLIS = 200
