package com.opentune.app.data.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.entity.PlayHistoryEntity
import com.opentune.app.domain.model.PlayedSong
import com.opentune.app.domain.model.RemovedPlay
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.PlayHistoryRepository
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class RoomPlayHistoryRepository @Inject constructor(private val store: LibraryStore) : PlayHistoryRepository {

    private val history = store.database.playHistoryDao()
    private val songs = store.database.librarySongDao()

    override fun recentlyPlayed(limit: Int): Flow<AppResult<List<PlayedSong>>> = store.observe("play_history", "song") {
        val refs = songs.historyRefs().refsBySong()
        history.rows(limit).mapNotNull { row ->
            row.song.toSong(refs)?.let { PlayedSong(it, Instant.ofEpochMilli(row.lastPlayedAt), row.playCount) }
        }
    }

    override suspend fun record(song: SongDetails): AppResult<Unit> = save(song, store.now(), plays = 1)

    override suspend fun restore(removed: RemovedPlay): AppResult<Unit> =
        save(removed.details, removed.lastPlayedAt.toEpochMilli(), removed.playCount)

    private suspend fun save(song: SongDetails, at: Long, plays: Int): AppResult<Unit> = store.change {
        store.saveSong(song)
        val before = history.find(song.id.value)
        history.save(
            PlayHistoryEntity(
                songId = song.id.value,
                lastPlayedAt = maxOf(at, before?.lastPlayedAt ?: at),
                playCount = (before?.playCount ?: 0) + plays,
            ),
        )
        history.trim(PlayHistoryRepository.MAX_SONGS)
    }

    override suspend fun remove(songId: SongId): AppResult<RemovedPlay?> = store.change {
        val play = history.find(songId.value)
        val song = songs.find(songId.value)
        history.delete(songId.value)
        if (play == null || song == null) null else RemovedPlay(song.toDetails(), Instant.ofEpochMilli(play.lastPlayedAt), play.playCount)
    }

    override suspend fun clear(): AppResult<Unit> = store.change { history.clear() }
}
