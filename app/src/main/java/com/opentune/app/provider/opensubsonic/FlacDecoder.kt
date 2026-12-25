package com.opentune.app.provider.opensubsonic

import android.media.MediaCodecList
import javax.inject.Inject

/**
 * Whether the phone can play FLAC. Android promises that only from 8.1 on: before that the player reads
 * the file, finds nothing to decode it with, and goes through the song in silence.
 */
internal fun interface FlacDecoder {
    fun isThere(): Boolean
}

internal class AndroidFlacDecoder @Inject constructor() : FlacDecoder {

    private val found by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { codec -> !codec.isEncoder && codec.supportedTypes.any { it.equals("audio/flac", ignoreCase = true) } }
    }

    override fun isThere(): Boolean = found
}
