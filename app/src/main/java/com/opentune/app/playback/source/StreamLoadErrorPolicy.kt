package com.opentune.app.playback.source

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo

/**
 * Media3's default retry policy, except that failures retrying can't fix are final at once:
 * no playable stream, a malformed song URI, and HTTP 403/404/410 (which [SongStreamDataSource]
 * has already refreshed once). Other errors, such as timeouts, keep Media3's default retries.
 */
@OptIn(UnstableApi::class)
class StreamLoadErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long =
        if (isPermanent(loadErrorInfo.exception)) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)

    internal companion object {
        fun isPermanent(error: Throwable): Boolean = generateSequence(error) { it.cause }.any {
            it is StreamUnavailableException ||
                it is InvalidSongUriException ||
                (it is InvalidResponseCodeException && it.responseCode in SongStreamDataSource.REFRESHABLE_STATUS_CODES)
        }
    }
}
