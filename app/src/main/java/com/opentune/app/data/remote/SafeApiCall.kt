package com.opentune.app.data.remote

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import io.ktor.client.plugins.ResponseException
import io.ktor.http.HttpStatusCode
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Runs a network call and maps its outcome to [AppResult], so remote failures reach callers the
 * same way regardless of provider:
 * - HTTP 404 / 410 → [AppError.NotFound]
 * - HTTP 408 / 429 / 5xx, and I/O failures including timeouts → [AppError.Network]
 * - other HTTP statuses, malformed bodies and anything else → [AppError.Unexpected]
 *
 * Coroutine cancellation is always rethrown.
 */
suspend fun <T> safeApiCall(block: suspend () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: ResponseException) {
    AppResult.Failure(e.response.status.toAppError())
} catch (e: IOException) {
    // Ktor's request, connect and socket timeout exceptions are IOExceptions too.
    AppResult.Failure(AppError.Network)
} catch (e: Exception) {
    // Includes JSON decoding errors (JsonConvertException, SerializationException).
    AppResult.Failure(AppError.Unexpected(e.message))
}

internal fun HttpStatusCode.toAppError(): AppError = when {
    this == HttpStatusCode.NotFound || this == HttpStatusCode.Gone -> AppError.NotFound
    this == HttpStatusCode.RequestTimeout || this == HttpStatusCode.TooManyRequests -> AppError.Network
    value in 500..599 -> AppError.Network
    else -> AppError.Unexpected("HTTP $value")
}
