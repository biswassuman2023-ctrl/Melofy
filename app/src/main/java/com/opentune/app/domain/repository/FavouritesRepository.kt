package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.FavouriteSong
import com.opentune.app.domain.model.RemovedFavourite
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import kotlinx.coroutines.flow.Flow

/** The songs the user has starred. */
interface FavouritesRepository {

    /** Every favourite, the newest first; ends after a [AppResult.Failure]. Collect again to retry. */
    fun favourites(): Flow<AppResult<List<FavouriteSong>>>

    /** Whether the song is a favourite, as saved. Says nothing at all if that can't be read. */
    fun isFavourite(songId: SongId): Flow<Boolean>

    /** Does nothing to a song that already is one. Fails for a song Melofy doesn't know. */
    suspend fun add(song: SongDetails): AppResult<Unit>

    /** What was removed, or null when the song wasn't a favourite. */
    suspend fun remove(songId: SongId): AppResult<RemovedFavourite?>

    /** Undoes [remove]: the song is back with the time it was first added. */
    suspend fun restore(removed: RemovedFavourite): AppResult<Unit>
}
