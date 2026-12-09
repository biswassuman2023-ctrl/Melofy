package com.opentune.app.playback.service

import androidx.media3.common.Player
import com.opentune.app.domain.model.ProviderId
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Warms the playback providers up on the user's first Play in this service's lifetime, never when
 * the service starts, restores the queue or a controller connects (CLAUDE.md §3.2).
 *
 * [onPlayRequested] returns at once: [warmUp] runs in [scope], in parallel with the song's own
 * loading, so it never delays playback. At most one warm-up runs at a time, so Play commands that
 * arrive close together start only one. When nothing warmed up (every provider failed or timed
 * out), the next Play tries again, up to [maxAttempts] warm-ups per service lifetime; once one
 * succeeds, no further warm-up runs. A failure never affects playback: the first resolve then does
 * the provider's setup itself.
 */
class FirstPlayWarmUp(
    private val scope: CoroutineScope,
    private val maxAttempts: Int = MAX_ATTEMPTS,
    private val onResult: (Set<ProviderId>) -> Unit = {},
    private val warmUp: suspend () -> Set<ProviderId>,
) : Player.Listener {

    init {
        require(maxAttempts >= 1) { "maxAttempts must be at least 1" }
    }

    private val running = AtomicBoolean(false)
    private val done = AtomicBoolean(false)
    private val attempts = AtomicInteger(0)

    /** The number of warm-ups started so far. */
    val attemptCount: Int get() = attempts.get()

    /** Starts a warm-up unless one is running, one succeeded, or [maxAttempts] were used. */
    fun onPlayRequested() {
        if (done.get() || attempts.get() >= maxAttempts) return
        if (!running.compareAndSet(false, true)) return
        if (done.get() || attempts.get() >= maxAttempts) {
            running.set(false)
            return
        }
        attempts.incrementAndGet()
        scope.launch {
            val warmed = try {
                warmUp()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptySet()
            }
            if (warmed.isNotEmpty()) done.set(true)
            running.set(false)
            onResult(warmed)
        }
    }

    /** A Play the user asked for: a controller's play (app, notification, headset, resumption). */
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) onPlayRequested()
    }

    companion object {
        /** Warm-ups allowed per service lifetime while none succeeds (e.g. while offline). */
        const val MAX_ATTEMPTS = 3
    }
}
