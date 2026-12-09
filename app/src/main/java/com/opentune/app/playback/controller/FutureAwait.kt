package com.opentune.app.playback.controller

import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.CancellationException as FutureCancellationException
import java.util.concurrent.ExecutionException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Suspends until this future completes (a small stand-in for `kotlinx-coroutines-guava`, D-3F-5).
 * A failed future throws its cause; a cancelled future cancels the caller. Cancelling the caller
 * cancels the future.
 */
internal suspend fun <T> ListenableFuture<T>.await(): T {
    if (isDone) return doneValue()
    return suspendCancellableCoroutine { continuation ->
        addListener(
            {
                try {
                    continuation.resume(doneValue())
                } catch (e: CancellationException) {
                    continuation.cancel(e)
                } catch (e: Throwable) {
                    continuation.resumeWithException(e)
                }
            },
            MoreExecutors.directExecutor(),
        )
        continuation.invokeOnCancellation { cancel(false) }
    }
}

private fun <T> ListenableFuture<T>.doneValue(): T = try {
    get()
} catch (e: ExecutionException) {
    throw e.cause ?: e
} catch (e: FutureCancellationException) {
    throw CancellationException("Future was cancelled").apply { initCause(e) }
}
