package com.opentune.app.playback.testing

import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SavedPlaybackState
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.model.SavedQueueEntry
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.source.SongUri
import java.time.Instant

/** Deterministic saved queues for the 3G emulator tests (provider id `test`, like [ScriptedPlaybackProvider]). */
object SavedQueues {
    val SAVED_AT: Instant = Instant.parse("2026-12-09T10:00:00Z")

    fun uri(id: String): String = SongUri(SongId(id), listOf(ProviderRef(ProviderId("test"), id))).toUriString()

    fun entry(id: String, position: Int, uri: String = uri(id), shuffle: Int? = null, durationMs: Long? = 30_000) =
        SavedQueueEntry(position, id, uri, "Song $id", "Artist", "Album", null, durationMs, shuffle)

    fun state(
        length: Int,
        currentIndex: Int,
        currentSongId: String?,
        positionMs: Long = 0,
        shuffle: Boolean = false,
        repeat: SavedRepeatMode = SavedRepeatMode.OFF,
        version: Int = SavedPlaybackState.FORMAT_VERSION,
        savedAt: Instant = SAVED_AT,
    ) = SavedPlaybackState(version, length, currentIndex, currentSongId, positionMs, shuffle, repeat, savedAt)

    fun queue(vararg ids: String, current: String = ids.first(), positionMs: Long = 0) = SavedQueue(
        ids.mapIndexed { index, id -> entry(id, index) },
        state(ids.size, ids.indexOf(current), current, positionMs),
    )
}
