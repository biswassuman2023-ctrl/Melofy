package com.opentune.app.testing

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.CannotCheck
import com.opentune.app.domain.model.PlaylistCheck
import com.opentune.app.domain.model.PlaylistChoice
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.repository.PlaylistRefreshRepository
import kotlinx.coroutines.flow.flowOf

/** Playlists made here, with nothing to compare them with. */
class FakePlaylistRefresh : PlaylistRefreshRepository {
    override fun isImported(id: PlaylistId) = flowOf(false)
    override suspend fun check(id: PlaylistId, onRead: (Int) -> Unit): PlaylistCheck = PlaylistCheck.Cannot(CannotCheck.NOT_IMPORTED)
    override suspend fun apply(token: String, choice: PlaylistChoice) = AppResult.Success(Unit)
}
