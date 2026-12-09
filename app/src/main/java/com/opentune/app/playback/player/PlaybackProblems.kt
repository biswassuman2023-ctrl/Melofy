package com.opentune.app.playback.player

import androidx.media3.common.PlaybackException
import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SourceFailure
import com.opentune.app.playback.source.SongStreamDataSource

/** What kind of problem stopped a song (CLAUDE.md §3.3). */
enum class PlaybackProblemKind {
    /** The song itself can't be played: no source, not found, no confident match, refused URL. Skipped. */
    SONG_UNAVAILABLE,

    /** The stream can't be decoded or parsed. Skipped. */
    UNSUPPORTED_FORMAT,

    /** No connection or a timeout. Playback stops on the song; Play retries it (D-3F-2). */
    NETWORK,

    /** Anything else. Treated like [NETWORK]: stop, never skip, so the queue isn't burnt through. */
    UNKNOWN,
    ;

    /** Song-level problems are skipped automatically; the others stop playback. */
    val isSongLevel: Boolean get() = this == SONG_UNAVAILABLE || this == UNSUPPORTED_FORMAT
}

/**
 * A playback problem the UI may explain. [occurrence] grows with every report, so two equal
 * problems in a row are still two events. [stoppedPlayback] = playback stayed on this song.
 */
data class PlaybackProblem(
    val songId: SongId?,
    val kind: PlaybackProblemKind,
    val failure: PlaybackFailure?,
    val stoppedPlayback: Boolean,
    val errorCode: Int,
    val occurrence: Long = 0,
)

/** What a player error's cause chain revealed, beyond Media3's error code. */
sealed interface ErrorEvidence {
    /** The resolver found no stream: the [PlaybackFailure] says why. */
    data class Unavailable(val failure: PlaybackFailure) : ErrorEvidence

    /** The item's URI is not a song URI. */
    data object InvalidSongUri : ErrorEvidence

    /** The stream URL answered with this HTTP status (after any refresh). */
    data class HttpStatus(val code: Int) : ErrorEvidence

    data object None : ErrorEvidence
}

/** Pure classification of player errors (unit-tested); see [PlaybackProblemKind]. */
object PlaybackProblems {

    fun classify(errorCode: Int, evidence: ErrorEvidence): PlaybackProblemKind = when (evidence) {
        is ErrorEvidence.Unavailable -> classify(evidence.failure)
        ErrorEvidence.InvalidSongUri -> PlaybackProblemKind.SONG_UNAVAILABLE
        is ErrorEvidence.HttpStatus -> classifyHttp(evidence.code)
        ErrorEvidence.None -> classifyCode(errorCode)
    }

    /**
     * A resolver failure is a network problem only when the song's sources that were tried all
     * failed for network reasons (error or timeout); otherwise the song itself is unavailable.
     */
    fun classify(failure: PlaybackFailure): PlaybackProblemKind {
        val attempts = when (failure) {
            PlaybackFailure.NoPlayableSource -> return PlaybackProblemKind.SONG_UNAVAILABLE
            is PlaybackFailure.AllSourcesFailed -> failure.attempts
            is PlaybackFailure.NoConfidentMatch -> failure.attempts
            is PlaybackFailure.FallbackTimedOut -> failure.attempts
        }
        return if (attempts.isNotEmpty() && attempts.all { it.isNetwork() }) {
            PlaybackProblemKind.NETWORK
        } else {
            PlaybackProblemKind.SONG_UNAVAILABLE
        }
    }

    private fun SourceFailure.isNetwork(): Boolean = when (this) {
        is SourceFailure.TimedOut -> true
        is SourceFailure.Failed -> error == AppError.Network
    }

    /** 403/404/410 were already refreshed once, so the URL is really refused; other statuses are server trouble. */
    private fun classifyHttp(code: Int): PlaybackProblemKind =
        if (code in SongStreamDataSource.REFRESHABLE_STATUS_CODES) PlaybackProblemKind.SONG_UNAVAILABLE else PlaybackProblemKind.NETWORK

    private fun classifyCode(code: Int): PlaybackProblemKind = when (code) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT,
        -> PlaybackProblemKind.NETWORK

        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        -> PlaybackProblemKind.SONG_UNAVAILABLE

        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        -> PlaybackProblemKind.UNSUPPORTED_FORMAT

        else -> PlaybackProblemKind.UNKNOWN
    }
}
