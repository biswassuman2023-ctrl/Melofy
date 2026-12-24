package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.LinkImport
import com.opentune.app.domain.model.LinkWork
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Playlists copied from a link. Pages are saved as they are read, so an import goes on whatever is on
 * screen and outlives Melofy being closed; it never starts again by itself. Nothing is in the library
 * until [save], and then the whole playlist is, at once.
 */
interface LinkImportRepository {

    /** The newest first: at most one unfinished, and those that became playlists. Ends after a failure. */
    val imports: Flow<AppResult<List<LinkImport>>>

    val work: StateFlow<LinkWork>

    /** Reads the playlist linked to in [text]. It takes the place of one that wasn't saved. */
    fun open(text: String)

    /** Reads the pages that are still missing. */
    fun goOn(id: String)

    /** Makes the playlist from what was read. */
    fun save(id: String)

    /** Forgets the import. A playlist made from it stays. */
    suspend fun discard(id: String)

    /** Forgets what went wrong, or what was finished last, and stops opening a link. */
    fun clear()
}
