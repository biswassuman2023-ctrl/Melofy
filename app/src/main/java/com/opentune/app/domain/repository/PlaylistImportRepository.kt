package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.PlaylistImport
import com.opentune.app.domain.model.ImportWork
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Playlists from the file Spotify sends its users on request. Nothing is asked of Spotify itself,
 * and no music source is asked for anything until the user starts an import. What was found is
 * saved as it is found, so an import that stopped can go on later.
 */
interface PlaylistImportRepository {

    /** The oldest first; ends after a failure. */
    val imports: Flow<AppResult<List<PlaylistImport>>>

    val work: StateFlow<ImportWork>

    /** Reads the playlists in the file at [address]; they wait until the user starts them. */
    suspend fun read(address: String): FileOutcome

    /** Looks for the songs of one import that still wait. One at a time: starting another stops the first. */
    fun start(id: String)

    fun stop()

    /** Looks again for the songs that weren't found. */
    suspend fun lookAgain(id: String)

    /** Forgets the import. The playlist made from it stays. */
    suspend fun discard(id: String)
}

/** Favourites and playlists as a file of the user's own, to keep or to take to another phone. */
interface LibraryCopyRepository {

    suspend fun saveTo(address: String): FileOutcome

    /** Adds what the file holds to the library. What is there already stays as it is. */
    suspend fun bringFrom(address: String): FileOutcome
}
