package com.opentune.app.playback.source

import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SourceFormat
import javax.inject.Inject
import javax.inject.Singleton

/** How a song's sound was got: the quality asked for, and what its source said of the file. */
data class StreamOrigin(
    /** Null for a song kept on the phone, which is read as it is. */
    val quality: AudioQuality? = null,
    /** Null when the source says nothing of its files. */
    val source: SourceFormat? = null,
    val isOnPhone: Boolean = false,
    /** The name of the source it plays from; null for a file on the phone. */
    val from: String? = null,
    val onOwnServer: Boolean = false,
)

/** How big the files just opened are, so the real bitrate of the playing song can be told, and where they came from. Kept for a few songs, in memory. */
@Singleton
class StreamSizes @Inject constructor() {
    private val bytes = Recent<Long>()
    private val origins = Recent<StreamOrigin>()

    @Synchronized
    fun opened(song: SongId, size: Long) = bytes.keep(song, size)

    @Synchronized
    fun came(song: SongId, from: StreamOrigin) {
        // Its size is told right after; an old one could be another copy's.
        bytes.remove(song)
        origins.keep(song, from)
    }

    @Synchronized
    fun of(song: SongId): Long? = bytes[song]

    @Synchronized
    fun originOf(song: SongId): StreamOrigin? = origins[song]

    private class Recent<T> : LinkedHashMap<SongId, T>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SongId, T>?) = size > KEPT

        fun keep(song: SongId, value: T) {
            remove(song)
            put(song, value)
        }
    }

    private companion object {
        const val KEPT = 8
    }
}
