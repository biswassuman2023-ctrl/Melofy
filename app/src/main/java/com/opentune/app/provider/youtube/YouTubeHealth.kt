package com.opentune.app.provider.youtube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.models.YouTubeClient
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ProviderHealth
import io.ktor.http.isSuccess

/**
 * Health check shared by YouTube's catalogue and playback providers: one small suggestions
 * request. A network failure means YouTube is unreachable; any other failure means it answers
 * but not as expected. Never throws (cancellation aside).
 */
internal suspend fun InnerTube.checkYouTubeHealth(): ProviderHealth {
    val result = youTubeApiCall {
        val response = getSearchSuggestions(YouTubeClient.WEB_REMIX, HEALTH_CHECK_QUERY)
        if (!response.status.isSuccess()) throw InnerTubeHttpException("health check", response.status)
    }
    return when (result) {
        is AppResult.Success -> ProviderHealth.Available
        is AppResult.Failure -> when (val error = result.error) {
            AppError.Network -> ProviderHealth.Unavailable("network")
            AppError.NotFound -> ProviderHealth.Degraded("not found")
            is AppError.Unexpected -> ProviderHealth.Degraded(error.message ?: "unexpected")
        }
    }
}

private const val HEALTH_CHECK_QUERY = "music"
