package com.opentune.app.data.di

import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import javax.inject.Singleton
import kotlinx.serialization.json.Json

/**
 * Shared networking objects. One client means one OkHttp connection pool for every provider.
 * Nothing injects it yet: the first approved remote provider will (and will add the INTERNET
 * permission with it).
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = networkJson()

    @Provides
    @Singleton
    fun provideHttpClient(json: Json): HttpClient = createHttpClient(OkHttp.create(), json)
}
