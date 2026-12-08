package com.opentune.app.provider.youtube

import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.extraction.StreamResolveException
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.remote.safeApiCall
import com.opentune.app.data.remote.toAppError

/**
 * [safeApiCall] for InnerTubeX calls, which report failures with their own exceptions:
 * - [InnerTubeHttpException] (a non-2xx answer): its status maps like the shared client's
 *   (404/410 → NotFound, 408/429/5xx → Network, others → Unexpected).
 * - [StreamResolveException] (stream extraction): see [toAppError].
 *
 * I/O failures become Network, anything else Unexpected, and cancellation is rethrown.
 */
internal suspend fun <T> youTubeApiCall(block: suspend () -> T): AppResult<T> {
    var mapped: AppError? = null
    val result = safeApiCall {
        try {
            block()
        } catch (e: InnerTubeHttpException) {
            mapped = e.status.toAppError()
            throw e
        } catch (e: StreamResolveException) {
            mapped = e.reason.toAppError(e.message)
            throw e
        }
    }
    return mapped?.let { AppResult.Failure(it) } ?: result
}

/**
 * Why InnerTubeX could not extract a stream. "This song can't be played here" reasons are
 * [AppError.NotFound], so the resolver moves on without marking YouTube unhealthy; only a network
 * failure is worth retrying.
 */
internal fun StreamResolveException.Reason.toAppError(message: String?): AppError = when (this) {
    StreamResolveException.Reason.NETWORK -> AppError.Network
    StreamResolveException.Reason.NO_PLAYABLE_STREAM,
    StreamResolveException.Reason.UNAVAILABLE,
    StreamResolveException.Reason.AGE_RESTRICTED,
    StreamResolveException.Reason.EXPLICIT_UNSUPPORTED,
    StreamResolveException.Reason.NO_MUSIC_VIDEO,
    -> AppError.NotFound
    StreamResolveException.Reason.UNKNOWN -> AppError.Unexpected("YouTube extraction: ${message ?: "unknown"}")
}
