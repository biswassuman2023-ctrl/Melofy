package com.opentune.app.data.repository

import com.opentune.app.data.local.dao.SongIdentityDao
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.SongIdentityRepository
import java.util.UUID
import javax.inject.Inject

/** Persists provider-ref → [SongId] mappings in Room; new ids are random UUIDs. */
class RoomSongIdentityRepository @Inject constructor(
    private val dao: SongIdentityDao,
) : SongIdentityRepository {

    override suspend fun songIdsFor(refs: Collection<ProviderRef>): Map<ProviderRef, SongId> {
        if (refs.isEmpty()) return emptyMap()
        val keys = refs.associateBy { it.providerId.value to it.externalId }
        val ids = dao.getOrCreate(keys.keys.toList()) { UUID.randomUUID().toString() }
        return keys.entries.associate { (key, ref) -> ref to SongId(ids.getValue(key)) }
    }
}
