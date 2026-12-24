package com.opentune.app.provider.api

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SourceFormat
import java.time.Instant

/**
 * A source of playable audio. It is independent of [CatalogProvider]: finding a song never
 * implies permission to play it. A provider that offers both implements both interfaces under
 * the same [id]; its playback setting is still stored separately from its catalogue setting.
 */
interface PlaybackProvider {
    /** Stable id, also used as a persistence key. Never change it after release. */
    val id: ProviderId

    /** Human-readable name, e.g. for settings and attribution. */
    val displayName: String

    /** Cheap reachability check. Implementations must not throw. */
    suspend fun checkHealth(): ProviderHealth

    /** Whether this provider can try [ref]. Normally true only for refs of its own [id]. Must be fast. */
    fun canPlay(ref: ProviderRef): Boolean

    /**
     * Looks up a stream for [ref], close to [quality]. Called just before playback, never ahead
     * of time, because stream URLs may expire. Use `AppError.NotFound` when this item can't be
     * played here, and `AppError.Network` for problems worth retrying.
     */
    suspend fun resolve(ref: ProviderRef, quality: AudioQuality): AppResult<StreamInfo>
}

/**
 * Optional: a playback provider whose first [PlaybackProvider.resolve] is slow because of one-time
 * setup (for example loading configuration) can do that setup early. Warming up never resolves a
 * song and never returns a stream.
 */
interface PlaybackWarmUpCapability {
    /** Does the one-time setup. A failure only means the first resolve does the setup itself. */
    suspend fun warmUp(): AppResult<Unit>
}

/**
 * Optional opt-in: this playback provider may play recordings that the matcher found on it for
 * songs from other providers (cross-provider fallback, CLAUDE.md §8.5). A provider that does not
 * implement it is never searched for fallback and never plays a saved match, whatever its
 * settings. Implement it only when the provider's terms allow that use and the provider also
 * offers a [CatalogProvider] under the same id.
 */
interface FallbackPlaybackCapability

/**
 * Optional: this playback provider really has lossless songs, so it may be asked for
 * `AudioQuality.LOSSLESS`. Any other provider is asked for its best (`HIGH`) instead, and Settings
 * says that lossless isn't there. Never implement it for a source that only offers compressed audio.
 */
interface LosslessPlaybackCapability

/**
 * Everything the player needs to open a stream. Never stored permanently: it is cached only
 * in memory, until [expiresAt].
 */
data class StreamInfo(
    val uri: String,
    /** Request headers the stream needs, e.g. a provider-required User-Agent. */
    val headers: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
    /** When [uri] stops working, if the provider knows. `null` means unknown. */
    val expiresAt: Instant? = null,
    /** What the source says of the file it holds, for the song's details; null when it says nothing. */
    val sourceFormat: SourceFormat? = null,
) {
    init {
        require(uri.isNotBlank()) { "Stream uri must not be blank" }
    }
}
