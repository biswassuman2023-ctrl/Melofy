package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.PlayedSong
import com.opentune.app.domain.model.RemovedPlay
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import kotlinx.coroutines.flow.Flow

/** The songs played most recently, each once. Kept to the newest [MAX_SONGS]. */
interface PlayHistoryRepository {

    /** The newest first, at most [limit]; ends after a failure. Collect again to retry. */
    fun recentlyPlayed(limit: Int = MAX_SONGS): Flow<AppResult<List<PlayedSong>>>

    /** Counts one play, now. */
    suspend fun record(song: SongDetails): AppResult<Unit>

    /** What was removed, or null when the song wasn't in the history. */
    suspend fun remove(songId: SongId): AppResult<RemovedPlay?>

    /** Undoes [remove]. A play recorded since then is kept too. */
    suspend fun restore(removed: RemovedPlay): AppResult<Unit>

    suspend fun clear(): AppResult<Unit>

    companion object {
        const val MAX_SONGS = 500
    }
}
