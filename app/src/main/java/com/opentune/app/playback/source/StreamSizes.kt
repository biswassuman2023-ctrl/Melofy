package com.opentune.app.playback.source

import com.opentune.app.domain.model.SongId
import javax.inject.Inject
import javax.inject.Singleton

/** How big the files just opened are, so the real bitrate of the playing song can be told. Kept for a few songs, in memory. */
@Singleton
class StreamSizes @Inject constructor() {
    private val bytes = object : LinkedHashMap<SongId, Long>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SongId, Long>?) = size > KEPT
    }

    @Synchronized
    fun opened(song: SongId, size: Long) {
        bytes.remove(song)
        bytes[song] = size
    }

    @Synchronized
    fun of(song: SongId): Long? = bytes[song]

    private companion object {
        const val KEPT = 8
    }
}
