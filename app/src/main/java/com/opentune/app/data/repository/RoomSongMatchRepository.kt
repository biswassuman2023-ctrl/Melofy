package com.opentune.app.data.repository

import com.opentune.app.data.local.dao.SongMatchDao
import com.opentune.app.data.local.entity.SongMatchEntity
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SongMatch
import com.opentune.app.domain.repository.SongMatchRepository
import java.time.Instant
import javax.inject.Inject

/** Stores accepted matches in the `song_match` table (CLAUDE.md §4.2, §8.5). */
class RoomSongMatchRepository @Inject constructor(
    private val dao: SongMatchDao,
) : SongMatchRepository {

    override suspend fun matchesFor(songId: SongId, matcherVersion: Int): List<SongMatch> =
        dao.matchesFor(songId.value, matcherVersion).mapNotNull { it.toDomainOrNull() }

    override suspend fun save(match: SongMatch): Boolean = dao.saveIfValid(match.toEntity())

    override suspend fun remove(songId: SongId, ref: ProviderRef) =
        dao.delete(songId.value, ref.providerId.value, ref.externalId)
}

private fun SongMatch.toEntity() = SongMatchEntity(
    songId = songId.value,
    providerId = ref.providerId.value,
    externalId = ref.externalId,
    confidence = confidence,
    matcherVersion = matcherVersion,
    matchedAt = matchedAt.toEpochMilli(),
)

/** A row that no longer passes validation (e.g. edited by hand) is ignored rather than crashing playback. */
private fun SongMatchEntity.toDomainOrNull(): SongMatch? = runCatching {
    SongMatch(
        songId = SongId(songId),
        ref = ProviderRef(ProviderId(providerId), externalId),
        confidence = confidence,
        matcherVersion = matcherVersion,
        matchedAt = Instant.ofEpochMilli(matchedAt),
    )
}.getOrNull()
