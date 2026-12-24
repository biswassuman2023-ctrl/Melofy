package com.opentune.app.domain.model

/**
 * What a source says of its own file, before anything is played. It explains what was sent; what is
 * really heard is only ever read from the sound itself. Whatever the source didn't say is null.
 */
data class SourceFormat(
    /** Such as FLAC or MP3. */
    val codec: String? = null,
    /** Bits a sample. */
    val bitDepth: Int? = null,
    /** Hertz. */
    val sampleRate: Int? = null,
    /** Bits a second. */
    val bitrate: Int? = null,
    /** False when the source was asked for another copy of it, such as an MP3. */
    val isSentAsItIs: Boolean = true,
)
