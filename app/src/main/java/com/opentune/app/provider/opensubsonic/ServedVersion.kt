package com.opentune.app.provider.opensubsonic

import com.opentune.app.domain.model.AudioQuality

/** Which copy of a song to ask the server for: the file itself, or an MP3 made from it. */
internal class ServedVersion(
    val isOriginal: Boolean,
    val asking: Array<Pair<String, String>>,
    val mimeType: String?,
    val extension: String,
)

/**
 * The file as it is whenever it fits the wanted quality; that is also the only way lossless stays
 * lossless. A larger one is asked for as MP3 at the quality's rate, and so is a format that Android
 * can't play, at any quality. FLAC is one of those only where the phone has no decoder for it.
 */
internal fun SubsonicSong.versionFor(quality: AudioQuality, playsFlac: Boolean): ServedVersion {
    val extension = suffix?.lowercase().orEmpty()
    val limit = quality.limit
    val rate = bitRate
    val fits = limit == null || (rate != null && rate <= limit)
    if (fits && extension in PLAYABLE && (extension != "flac" || playsFlac) && !looksLikeAlac(extension)) {
        return ServedVersion(true, arrayOf("format" to "raw"), contentType, extension)
    }
    return ServedVersion(false, arrayOf("format" to "mp3", "maxBitRate" to "${limit ?: BEST_MP3}"), "audio/mpeg", "mp3")
}

/** Apple Lossless hides in the same files as AAC, and most phones can't play it. AAC never needs this much. */
private fun SubsonicSong.looksLikeAlac(extension: String): Boolean = extension in setOf("m4a", "mp4") && (bitRate ?: 0) > MOST_AAC

/** In kbit/s; null is no limit. */
private val AudioQuality.limit: Int?
    get() = when (this) {
        AudioQuality.LOW -> 96
        AudioQuality.NORMAL -> 192
        AudioQuality.HIGH -> BEST_MP3
        AudioQuality.LOSSLESS -> null
    }

private const val BEST_MP3 = 320
private const val MOST_AAC = 512
private val PLAYABLE = setOf("flac", "mp3", "ogg", "oga", "opus", "m4a", "mp4", "aac", "wav", "webm", "mka")
