package com.opentune.app.data.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.data.local.dao.PlaybackQueueDao
import com.opentune.app.data.local.entity.PlaybackStateEntity
import com.opentune.app.data.local.entity.QueueItemEntity
import com.opentune.app.domain.model.SavedPlaybackState
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.model.SavedQueueEntry
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.domain.repository.PlaybackQueueRepository
import java.time.Instant
import javax.inject.Inject

/** Stores the playback queue in `queue_item` and `playback_state` (CLAUDE.md §3.4, §4.2). */
class RoomPlaybackQueueRepository @Inject constructor(
    private val dao: PlaybackQueueDao,
) : PlaybackQueueRepository {

    override suspend fun load(): AppResult<SavedQueue?> = appResultOf {
        val (items, state) = dao.snapshot()
        state?.let { SavedQueue(items.map { it.toDomain() }, it.toDomain()) }
    }

    override suspend fun saveQueue(queue: SavedQueue): AppResult<Unit> = appResultOf {
        dao.replace(queue.entries.map { it.toEntity() }, queue.state.toEntity())
    }

    override suspend fun saveState(state: SavedPlaybackState): AppResult<Unit> = appResultOf {
        dao.writeState(state.toEntity())
    }
}

private fun QueueItemEntity.toDomain() = SavedQueueEntry(
    position = position,
    songId = songId,
    songUri = songUri,
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    durationMs = durationMs,
    shufflePosition = shufflePosition,
)

private fun SavedQueueEntry.toEntity() = QueueItemEntity(
    position = position,
    songId = songId,
    songUri = songUri,
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    durationMs = durationMs,
    shufflePosition = shufflePosition,
)

private fun PlaybackStateEntity.toDomain() = SavedPlaybackState(
    formatVersion = formatVersion,
    queueLength = queueLength,
    currentIndex = currentIndex,
    currentSongId = currentSongId,
    positionMs = positionMs,
    shuffleEnabled = shuffleEnabled,
    repeatMode = SavedRepeatMode.fromName(repeatMode),
    savedAt = Instant.ofEpochMilli(savedAt),
)

private fun SavedPlaybackState.toEntity() = PlaybackStateEntity(
    formatVersion = formatVersion,
    queueLength = queueLength,
    currentIndex = currentIndex,
    currentSongId = currentSongId,
    positionMs = positionMs,
    shuffleEnabled = shuffleEnabled,
    repeatMode = repeatMode.name,
    savedAt = savedAt.toEpochMilli(),
)
