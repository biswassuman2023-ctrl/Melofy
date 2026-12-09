package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.MatchMetadata
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.SongId
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.testing.FakePlaybackProvider
import com.opentune.app.testing.InMemoryPlaybackProviderSettingsRepository
import com.opentune.app.testing.InMemoryProviderSettingsRepository
import com.opentune.app.testing.InMemorySongMatchRepository
import com.opentune.app.testing.MutableClock
import com.opentune.app.testing.ref
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** The song the fallback tests try to play: its own ref is on "alpha", which never has it. */
internal object FallbackSong {
    val id = SongId("song-1")
    val ownRef = ref("alpha", "a1")
    val match = MatchMetadata("Hold On", listOf("Ada Lane"), album = "Northern", duration = 200.seconds)
    val request = StreamRequest(id, listOf(ownRef), match)

    /** A catalogue song describing the same recording as [match], under [ref]. */
    fun same(ref: ProviderRef, title: String = match.title, duration: Duration = 200.seconds) = CatalogSong(
        ref = ref,
        title = title,
        artists = listOf(ArtistCredit("Ada Lane")),
        album = AlbumCredit("Northern"),
        duration = duration,
        artwork = null,
    )

    /** "alpha": plays the song's own ref, which is never found. */
    fun alpha() = FakePlaybackProvider("alpha").apply { defaultResult = { AppResult.Failure(AppError.NotFound) } }
}

/** A catalogue whose answer depends on the query; records every query. */
internal class ScriptedCatalog(
    id: String,
    var searchDelay: Duration = Duration.ZERO,
    var answer: (String) -> AppResult<CatalogSearchPage> = { AppResult.Success(CatalogSearchPage()) },
) : CatalogProvider {
    override val id = ProviderId(id)
    override val displayName = id
    val queries = mutableListOf<String>()
    val limits = mutableListOf<Int>()

    override suspend fun checkHealth(): ProviderHealth = ProviderHealth.Available

    override suspend fun search(query: String, types: Set<SearchType>, limit: Int): AppResult<CatalogSearchPage> {
        queries += query
        limits += limit
        check(types == setOf(SearchType.SONG)) { "fallback must search songs only" }
        delay(searchDelay)
        return answer(query)
    }

    companion object {
        fun answering(id: String, vararg songs: CatalogSong) =
            ScriptedCatalog(id, answer = { AppResult.Success(CatalogSearchPage(songs = songs.toList())) })
    }
}

/** The real resolver, fallback and registries around fakes. */
internal class FallbackTestRig(
    playback: List<PlaybackProvider>,
    catalogs: List<CatalogProvider>,
    playbackSettings: Map<ProviderId, ProviderSetting> = emptyMap(),
    catalogSettings: Map<ProviderId, ProviderSetting> = emptyMap(),
    config: FallbackConfig = FallbackConfig(),
    val clock: MutableClock = MutableClock(),
) {
    val matches = InMemorySongMatchRepository(mutableMapOf(FallbackSong.id to setOf(FallbackSong.ownRef)))
    val playbackRegistry = PlaybackProviderRegistry(playback.toSet(), InMemoryPlaybackProviderSettingsRepository(playbackSettings))
    val catalogRegistry = ProviderRegistry(catalogs.toSet(), InMemoryProviderSettingsRepository(catalogSettings))
    val cache = StreamCache(clock)
    val fallback = CatalogMatchFallback(playbackRegistry, catalogRegistry, matches, cache, clock, config)
    val resolver = PlaybackResolver(playbackRegistry, cache, fallback)

    suspend fun play(request: StreamRequest = FallbackSong.request) = resolver.resolve(request, AudioQuality.HIGH)

    suspend fun refresh(request: StreamRequest = FallbackSong.request) =
        resolver.resolve(request, AudioQuality.HIGH, ResolvePurpose.REFRESH)
}
