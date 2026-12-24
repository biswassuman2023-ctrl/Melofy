package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.PlaylistCheck
import com.opentune.app.domain.model.PlaylistChoice
import com.opentune.app.domain.model.PlaylistId
import kotlinx.coroutines.flow.Flow

/** Looks, when the user asks, whether an imported playlist changed where it came from. Never by itself, and never the other way. */
interface PlaylistRefreshRepository {

    /** Whether [id] was imported and what it was imported from is still known. */
    fun isImported(id: PlaylistId): Flow<Boolean>

    /** Compares with the source, read to its end; [onRead] is told how many songs so far. Changes nothing. */
    suspend fun check(id: PlaylistId, onRead: (Int) -> Unit = {}): PlaylistCheck

    /**
     * Takes over what [choice] says of the check [token]. It works on the playlist as it is by then, so
     * edits made meanwhile are kept. All of it happens, or nothing.
     */
    suspend fun apply(token: String, choice: PlaylistChoice): AppResult<Unit>
}
