package com.opentune.app.provider.youtube

import com.metrolist.innertubex.InnerTube
import com.opentune.app.core.common.dispatcher.DefaultDispatcher
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.map
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.provider.api.OfflineCapability
import com.opentune.app.provider.api.OfflineSource
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.api.PlaybackWarmUpCapability
import com.opentune.app.provider.api.StreamInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Plays YouTube songs through [YouTubeStreamExtractor] (InnerTubeX's extractor, black box only;
 * CLAUDE.md principle 1). Registered by [YouTubeModule].
 *
 * - Only single-file audio over plain HTTP is accepted, because that is what the Media3 engine
 *   plays (§3.1). SABR, bounded-range and video streams are refused as [AppError.NotFound].
 * - Extraction runs on the `@DefaultDispatcher`: InnerTubeX's player-code work is CPU-bound.
 * - The stream's own headers and `expiresAt` are passed on, so [StreamInfo] caching follows
 *   YouTube's expiry (about 30 minutes in the 3D.2 probe).
 * - A song kept on the phone ([OfflineCapability]) is that same stream, saved whole. Of a music
 *   video that is its sound. What can't be streamed can't be saved either.
 */
class YouTubePlaybackProvider @Inject constructor(
    private val extractor: YouTubeStreamExtractor,
    private val innerTube: InnerTube,
    @param:DefaultDispatcher private val extractionDispatcher: CoroutineDispatcher,
) : PlaybackProvider, PlaybackWarmUpCapability, OfflineCapability {

    override val id = YouTubeProvider.ID
    override val displayName = YouTubeProvider.DISPLAY_NAME

    override suspend fun checkHealth(): ProviderHealth = innerTube.checkYouTubeHealth()

    override fun canPlay(ref: ProviderRef): Boolean = ref.providerId == id && VIDEO_ID.matches(ref.externalId)

    override suspend fun resolve(ref: ProviderRef, quality: AudioQuality): AppResult<StreamInfo> =
        stream(ref, quality).map { it.toStreamInfo() }

    /** In the best quality. Asked again, YouTube may choose another format, so a part is never continued. */
    override suspend fun offline(ref: ProviderRef): AppResult<OfflineSource> = stream(ref, AudioQuality.HIGH).map { stream ->
        OfflineSource(
            uri = stream.url,
            extension = if (stream.format() == "audio/mp4") "m4a" else "webm",
            size = stream.contentLengthBytes?.takeIf { it > 0 },
            resumable = false,
            headers = stream.headers,
            piece = PIECE,
        )
    }

    private suspend fun stream(ref: ProviderRef, quality: AudioQuality): AppResult<YouTubeAudioStream> {
        if (!canPlay(ref)) return AppResult.Failure(AppError.NotFound)
        val extracted = youTubeApiCall {
            withContext(extractionDispatcher) { extractor.extract(ref.externalId, quality) }
        }
        return when (extracted) {
            is AppResult.Failure -> extracted
            is AppResult.Success -> extracted.value?.takeIf(::isPlayable)?.let { AppResult.Success(it) }
                ?: AppResult.Failure(AppError.NotFound)
        }
    }

    /** Loads YouTube's player configuration ahead of the first song (3D.2: about 1.6 s cold, 0.2 s warm). */
    override suspend fun warmUp(): AppResult<Unit> = youTubeApiCall {
        withContext(extractionDispatcher) { extractor.prewarm() }
    }

    private fun isPlayable(stream: YouTubeAudioStream): Boolean =
        !stream.isSabr && !stream.requiresBoundedRange && stream.mimeType?.startsWith("audio/") != false

    private fun YouTubeAudioStream.format() = mimeType?.substringBefore(';')?.trim()

    private fun YouTubeAudioStream.toStreamInfo() = StreamInfo(
        uri = url,
        headers = headers,
        mimeType = format(),
        expiresAt = expiresAt,
    )

    private companion object {
        /** One long request for a whole song is sent hardly faster than it plays (measured 2026-12-25, §4.5). */
        const val PIECE = 1024 * 1024L

        /** YouTube video ids: 11 characters of URL-safe base64. */
        val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    }
}
