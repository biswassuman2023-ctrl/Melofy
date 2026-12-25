package com.opentune.app.domain.repository

import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import kotlinx.coroutines.flow.Flow

/** The songs the user picked from Search, most recent first, each once. They stay on this phone. */
interface SearchedSongsRepository {
    val songs: Flow<List<Song>>

    /** Makes [song] the most recent one. */
    suspend fun record(song: Song)

    suspend fun remove(songId: SongId)

    suspend fun clear()
}
