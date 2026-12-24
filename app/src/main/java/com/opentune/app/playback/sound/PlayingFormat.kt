package com.opentune.app.playback.sound

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.source.StreamOrigin
import com.opentune.app.playback.source.StreamSizes

/**
 * What the playing file really is, read from the file by the player, never from a setting or from
 * what a source promised. Whatever isn't known is null.
 */
data class PlayingFormat(
    val songId: SongId,
    /** Such as Opus, AAC or FLAC. */
    val codec: String?,
    val lossless: Boolean,
    /** Bits a second, averaged over the whole file; else what the file says of itself. */
    val bitrate: Int?,
    /** Hertz. */
    val sampleRate: Int?,
    /** Bits a sample. Only lossless files have one. */
    val bitDepth: Int?,
    /** What was asked for and what the source said of its file, to explain the rest. */
    val origin: StreamOrigin? = null,
)

/** Reads the current song's format, with [bytes] the size of its file if known. */
@OptIn(UnstableApi::class)
internal fun playingFormat(songId: SongId, format: Format, bytes: Long?, durationMs: Long): PlayingFormat {
    val mime = format.sampleMimeType
    val lossless = mime in LOSSLESS
    val average = bytes?.takeIf { it > 0 && durationMs > 0 }?.let { it * BITS_PER_BYTE * MILLIS_PER_SECOND / durationMs }
    return PlayingFormat(
        songId = songId,
        codec = mime?.let { NAMES[it] ?: it.substringAfter('/').uppercase() },
        lossless = lossless,
        bitrate = average?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: format.bitrate.known(),
        sampleRate = format.sampleRate.known(),
        bitDepth = if (lossless) bitDepth(format.pcmEncoding) else null,
    )
}

/** The current song's format, or null until its file has been opened. Called on the player's thread. */
@OptIn(UnstableApi::class)
internal fun Player.readPlayingFormat(sizes: StreamSizes): PlayingFormat? {
    val songId = currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }?.let(::SongId) ?: return null
    val audio = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected } ?: return null
    val format = (0 until audio.length).firstOrNull(audio::isTrackSelected)?.let(audio::getTrackFormat) ?: return null
    return playingFormat(songId, format, sizes.of(songId), duration).copy(origin = sizes.originOf(songId))
}

private fun Int.known(): Int? = takeIf { it != Format.NO_VALUE && it > 0 }

@OptIn(UnstableApi::class)
private fun bitDepth(encoding: Int): Int? = when (encoding) {
    C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 16
    C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 32
    else -> null
}

private val LOSSLESS = setOf(MimeTypes.AUDIO_FLAC, MimeTypes.AUDIO_ALAC, MimeTypes.AUDIO_RAW)

private val NAMES = mapOf(
    MimeTypes.AUDIO_OPUS to "Opus",
    MimeTypes.AUDIO_AAC to "AAC",
    MimeTypes.AUDIO_MPEG to "MP3",
    MimeTypes.AUDIO_VORBIS to "Vorbis",
    MimeTypes.AUDIO_FLAC to "FLAC",
    MimeTypes.AUDIO_ALAC to "ALAC",
    MimeTypes.AUDIO_RAW to "PCM",
)

private const val BITS_PER_BYTE = 8
private const val MILLIS_PER_SECOND = 1_000
