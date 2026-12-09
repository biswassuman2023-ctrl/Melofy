package com.opentune.app.playback.session

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * What the session callback needs from queue restoring (3G, CLAUDE.md §3.4): songs set or added
 * by controllers wait for [restored], so they land on top of the restored queue instead of being
 * overwritten by it; [resumption] answers Media3's playback resumption.
 */
@OptIn(UnstableApi::class)
interface SessionQueueGate {
    /** Completes (never fails) once the startup restore has finished, whatever its outcome. */
    val restored: ListenableFuture<*>

    /** The saved queue for Media3's playback resumption; fails when there is nothing to resume. */
    fun resumption(isForPlayback: Boolean): ListenableFuture<MediaItemsWithStartPosition>

    /** No restoring: nothing to wait for, nothing to resume. */
    @OptIn(UnstableApi::class)
    object None : SessionQueueGate {
        override val restored: ListenableFuture<*> = Futures.immediateFuture(Unit)

        override fun resumption(isForPlayback: Boolean): ListenableFuture<MediaItemsWithStartPosition> =
            Futures.immediateFailedFuture(UnsupportedOperationException("Nothing to resume"))
    }
}
