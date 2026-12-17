package com.opentune.app.playback.testing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.repository.PlaybackProviderSettingsRepository
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.api.PlaybackWarmUpCapability
import com.opentune.app.provider.api.StreamInfo
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.provider.resolver.PlaybackResolver
import com.opentune.app.provider.resolver.StreamCache
import java.time.Clock
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * A synthetic playback provider: [onResolve] gets the ref and the 1-based call number, and
 * [onWarmUp] the 1-based warm-up number (succeeds at once by default; no network).
 */
class ScriptedPlaybackProvider(
    override val id: ProviderId = ProviderId("test"),
    var onResolve: suspend (ProviderRef, Int) -> AppResult<StreamInfo> = { _, _ -> AppResult.Failure(AppError.NotFound) },
) : PlaybackProvider, PlaybackWarmUpCapability {
    private val calls = AtomicInteger()
    val resolveCount: Int get() = calls.get()
    private val warmUps = AtomicInteger()

    /** Every song asked for, with the quality it was asked in. */
    val asked = CopyOnWriteArrayList<Pair<String, AudioQuality>>()
    val warmUpCount: Int get() = warmUps.get()

    @Volatile var onWarmUp: suspend (Int) -> AppResult<Unit> = { AppResult.Success(Unit) }

    override val displayName = "Scripted"

    override suspend fun checkHealth(): ProviderHealth = ProviderHealth.Available

    override fun canPlay(ref: ProviderRef): Boolean = ref.providerId == id

    override suspend fun resolve(ref: ProviderRef, quality: AudioQuality): AppResult<StreamInfo> {
        asked += ref.externalId to quality
        return onResolve(ref, calls.incrementAndGet())
    }

    override suspend fun warmUp(): AppResult<Unit> = onWarmUp(warmUps.incrementAndGet())

    fun ref(externalId: String = "song-1") = ProviderRef(id, externalId)
}

class InMemoryPlaybackSettings : PlaybackProviderSettingsRepository {
    override val settings = MutableStateFlow<Map<ProviderId, ProviderSetting>>(emptyMap())
    override suspend fun save(id: ProviderId, setting: ProviderSetting) = settings.update { it + (id to setting) }
}

/** The real 3A registry, cache and resolver around [provider]. */
fun resolverFor(provider: PlaybackProvider): Pair<PlaybackResolver, PlaybackProviderRegistry> {
    val registry = PlaybackProviderRegistry(setOf(provider), InMemoryPlaybackSettings())
    return PlaybackResolver(registry, StreamCache(Clock.systemUTC())) to registry
}

fun streamAt(url: String, headers: Map<String, String> = emptyMap()): AppResult<StreamInfo> =
    AppResult.Success(StreamInfo(uri = url, headers = headers))
