package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.FileFilter
import com.opentune.app.domain.model.FileImport
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.FileReading
import com.opentune.app.domain.model.FileTrack
import com.opentune.app.domain.model.FileWork
import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.SongChoices
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Playlists from the file Spotify sends its users on request. The file is read once and never kept;
 * nothing is asked of Spotify, and no music source is asked for anything until [look]. What was found
 * is saved song by song, so an import that stopped goes on later. Nothing is in the library until
 * [save], and then the whole playlist is, at once.
 */
interface PlaylistImportRepository {

    /** The newest first; ends after a failure. */
    val imports: Flow<AppResult<List<FileImport>>>

    val work: StateFlow<FileWork>

    /** The first [limit] entries that [filter] lets through, in the file's order. */
    fun tracks(id: String, filter: FileFilter, limit: Int): Flow<List<FileTrack>>

    /** One entry; null once it is gone. */
    fun track(id: String, position: Int): Flow<FileTrack?>

    /** Reads the playlists in the files at [addresses], JSON or the ZIP they come in. */
    suspend fun read(addresses: List<String>): FileReading

    /** Looks for the ticked songs that still wait. One import at a time: another one stops the first. */
    fun look(id: String)

    fun pause()

    /** Looks again for the songs that weren't found. */
    suspend fun lookAgain(id: String)

    suspend fun pick(id: String, position: Int, picked: Boolean)

    /** Every song of the playlist at once. */
    suspend fun pickAll(id: String, picked: Boolean)

    /** What the user's music sources have for [words]. */
    suspend fun search(words: String): SongChoices

    /** [song] is the one the entry stands for, whatever was found before. */
    suspend fun choose(id: String, position: Int, song: FoundSong)

    /** Makes the playlist from the ticked songs that were found or chosen. */
    fun save(id: String)

    /** Forgets the import. A playlist made from it stays. */
    suspend fun discard(id: String)

    /** Forgets what went wrong last. */
    fun clear()
}

/** Favourites and playlists as a file of the user's own, to keep or to take to another phone. */
interface LibraryCopyRepository {

    suspend fun saveTo(address: String): FileOutcome

    /** Adds what the file holds to the library. What is there already stays as it is. */
    suspend fun bringFrom(address: String): FileOutcome
}
