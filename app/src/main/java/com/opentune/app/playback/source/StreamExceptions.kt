package com.opentune.app.playback.source

import androidx.media3.common.PlaybackException
import com.opentune.app.domain.model.PlaybackFailure
import java.io.IOException

/** No provider could give a stream for the song; [failure] says why. Not retried by the player. */
class StreamUnavailableException(val failure: PlaybackFailure) :
    IOException("No playable stream: $failure")

/** The player was given a URI that is not a [SongUri]. Not retried by the player. */
class InvalidSongUriException(uri: String) : IOException("Not a song URI: $uri")

/** The [PlaybackFailure] behind this player error, or null when it has another cause. */
fun PlaybackException.playbackFailure(): PlaybackFailure? =
    generateSequence<Throwable>(this) { it.cause }
        .filterIsInstance<StreamUnavailableException>()
        .firstOrNull()
        ?.failure
