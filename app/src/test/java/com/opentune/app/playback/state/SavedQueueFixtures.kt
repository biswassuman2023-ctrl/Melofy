package com.opentune.app.playback.state

import com.opentune.app.domain.model.MatchMetadata
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SavedPlaybackState
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.model.SavedQueueEntry
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.source.SongUri
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

/** Deterministic saved queues for the 3G tests. */
object SavedQueueFixtures {
    val SAVED_AT: Instant = Instant.parse("2026-12-09T10:00:00Z")

    /** A song address for [id], with match metadata (the current format). */
    fun uri(id: String): String = SongUri.of(
        SongId(id),
        listOf(ProviderRef(ProviderId("test"), id)),
        MatchMetadata(title = "Song $id", artists = listOf("Artist"), duration = 200.seconds),
    ).toUriString()

    /** A song address for [id] without match metadata (the Phase 3B format). */
    fun oldUri(id: String): String = SongUri(SongId(id), listOf(ProviderRef(ProviderId("test"), id))).toUriString()

    fun entry(id: String, position: Int, uri: String = uri(id), durationMs: Long? = 200_000, shuffle: Int? = null) =
        SavedQueueEntry(position, id, uri, "Song $id", "Artist", null, null, durationMs, shuffle)

    fun state(
        length: Int,
        currentIndex: Int = 0,
        currentSongId: String? = null,
        positionMs: Long = 0,
        shuffle: Boolean = false,
        repeat: SavedRepeatMode = SavedRepeatMode.OFF,
        version: Int = SavedPlaybackState.FORMAT_VERSION,
    ) = SavedPlaybackState(version, length, currentIndex, currentSongId, positionMs, shuffle, repeat, SAVED_AT)

    /** A queue of [ids] in order, current [current] at [positionMs]. */
    fun queue(vararg ids: String, current: String = ids.first(), positionMs: Long = 0): SavedQueue = SavedQueue(
        ids.mapIndexed { index, id -> entry(id, index) },
        state(ids.size, ids.indexOf(current), current, positionMs),
    )
}
