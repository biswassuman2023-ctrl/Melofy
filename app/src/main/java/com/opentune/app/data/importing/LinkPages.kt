package com.opentune.app.data.importing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.provider.api.LinkedPage
import com.opentune.app.provider.api.PlaylistLinkCapability
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** One page of a linked playlist, asked for once more when the connection failed; running out of time counts as that. */
internal suspend fun PlaylistLinkCapability.pageOrAskAgain(playlist: String, next: String?): AppResult<LinkedPage> {
    suspend fun once() = withTimeoutOrNull(PAGE_TIMEOUT) { playlistPage(playlist, next) } ?: AppResult.Failure(AppError.Network)
    val first = once()
    if (first != AppResult.Failure(AppError.Network)) return first
    delay(RETRY_AFTER)
    return once()
}

private val PAGE_TIMEOUT = 15.seconds
private val RETRY_AFTER = 1.seconds

/** Between two pages, so a long playlist isn't fifty requests at once. */
internal val PAUSE_BETWEEN_PAGES = 400.milliseconds
