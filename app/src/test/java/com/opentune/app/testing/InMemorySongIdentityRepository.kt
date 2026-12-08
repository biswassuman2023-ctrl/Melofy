package com.opentune.app.testing

import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.SongIdentityRepository

/** Hands out sequential ids ("song-1", "song-2", ...) and remembers them per ref. */
class InMemorySongIdentityRepository : SongIdentityRepository {
    private val ids = mutableMapOf<ProviderRef, SongId>()

    override suspend fun songIdsFor(refs: Collection<ProviderRef>): Map<ProviderRef, SongId> =
        refs.associateWith { ref -> ids.getOrPut(ref) { SongId("song-${ids.size + 1}") } }
}
