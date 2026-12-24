package com.opentune.app.provider.youtube

import android.util.Log
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.PlaybackProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import javax.inject.Qualifier
import javax.inject.Singleton

/** The HTTP client InnerTubeX runs on ([createYouTubeHttpClient]), kept apart from the shared one. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class YouTubeHttpClient

/**
 * Registers YouTube (InnerTubeX) as a catalogue and a playback provider (CLAUDE.md §8.7). Removing
 * this module removes YouTube from the app; instrumented tests replace it with an empty module so
 * they never reach YouTube.
 *
 * InnerTubeX is wired exactly like the 3D.2 probe: no `TokenProvider` (the library's
 * `UnavailableTokenProvider` default), no sign-in, and player configuration kept in memory only
 * (`PlayerConfigRepository.disabled()`), so nothing YouTube sends is written to disk.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class YouTubeModule {

    @Binds
    @IntoSet
    abstract fun bindCatalogProvider(provider: YouTubeCatalogProvider): CatalogProvider

    @Binds
    @IntoSet
    abstract fun bindPlaybackProvider(provider: YouTubePlaybackProvider): PlaybackProvider

    companion object {

        @Provides
        @Singleton
        @YouTubeHttpClient
        fun provideHttpClient(): HttpClient = createYouTubeHttpClient(OkHttp.create())

        @Provides
        @Singleton
        fun provideInnerTube(@YouTubeHttpClient httpClient: HttpClient): InnerTube = InnerTube(httpClient = httpClient)

        @Provides
        @Singleton
        fun provideExtractor(@YouTubeHttpClient httpClient: HttpClient, innerTube: InnerTube): InnerTubeExtractor =
            openExtractor(httpClient, innerTube)

        /** The first session is the catalogue's own; a later one is only for playback (see [RenewingStreamExtractor]). */
        @Provides
        @Singleton
        fun provideStreamExtractor(@YouTubeHttpClient httpClient: HttpClient, first: InnerTubeExtractor): YouTubeStreamExtractor =
            RenewingStreamExtractor(
                first = InnerTubeStreamExtractor(first),
                onRenewed = { why -> Log.w("OpenTunePlayback", "New YouTube playback session: $why") },
            ) { InnerTubeStreamExtractor(openExtractor(httpClient, InnerTube(httpClient = httpClient))) }

        internal fun openExtractor(httpClient: HttpClient, innerTube: InnerTube): InnerTubeExtractor {
            val store = RemotePlayerConfigStore(httpClient = httpClient, repository = PlayerConfigRepository.disabled())
            val cipher = YouTubeCipherService(httpClient, store)
            return InnerTubeExtractor(
                configParser = YtConfigParserImpl(httpClient, innerTube, store, cipherService = cipher),
                cipherService = cipher,
                innerTube = innerTube,
            )
        }
    }
}
