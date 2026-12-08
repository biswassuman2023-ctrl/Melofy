package com.opentune.app.testing

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.api.StreamInfo
import java.time.Instant
import kotlin.time.Duration
import kotlinx.coroutines.delay

/**
 * Configurable playback provider for tests. Plays refs of its own id. Answers come from
 * [enqueue]d results first, then from [defaultResult] (a stream for the ref).
 */
class FakePlaybackProvider(
    id: String,
    override val displayName: String = id.replaceFirstChar { it.uppercase() },
    var health: ProviderHealth = ProviderHealth.Available,
    var resolveDelay: Duration = Duration.ZERO,
) : PlaybackProvider {
    override val id = ProviderId(id)
    val resolveCalls = mutableListOf<Pair<ProviderRef, AudioQuality>>()
    var defaultResult: (ProviderRef) -> AppResult<StreamInfo> = { AppResult.Success(streamFor(it)) }
    var resolveThrows: Exception? = null
    var healthThrows: Exception? = null
    var canPlayThrows: Exception? = null
    private val queued = ArrayDeque<AppResult<StreamInfo>>()

    fun enqueue(vararg results: AppResult<StreamInfo>) {
        queued.addAll(results)
    }

    override suspend fun checkHealth(): ProviderHealth {
        healthThrows?.let { throw it }
        return health
    }

    override fun canPlay(ref: ProviderRef): Boolean {
        canPlayThrows?.let { throw it }
        return ref.providerId == id
    }

    override suspend fun resolve(ref: ProviderRef, quality: AudioQuality): AppResult<StreamInfo> {
        resolveCalls += ref to quality
        delay(resolveDelay)
        resolveThrows?.let { throw it }
        return queued.removeFirstOrNull() ?: defaultResult(ref)
    }
}

fun ref(provider: String, externalId: String) = ProviderRef(ProviderId(provider), externalId)

fun streamFor(ref: ProviderRef, expiresAt: Instant? = null) = StreamInfo(
    uri = "https://stream.test/${ref.providerId}/${ref.externalId}",
    mimeType = "audio/mpeg",
    expiresAt = expiresAt,
)
