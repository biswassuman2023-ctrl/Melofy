package com.opentune.app.testing

import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SongMatch
import com.opentune.app.domain.repository.SongMatchRepository

/**
 * [SongMatchRepository] in memory, following the same rules as the Room one: one match per song
 * and provider, only for songs in [identities], never for a ref the song already owns.
 */
class InMemorySongMatchRepository(
    val identities: MutableMap<SongId, Set<ProviderRef>> = mutableMapOf(),
) : SongMatchRepository {
    val matches = mutableListOf<SongMatch>()
    var failWith: Exception? = null
    var readCalls = 0
        private set

    override suspend fun matchesFor(songId: SongId, matcherVersion: Int): List<SongMatch> {
        readCalls++
        failWith?.let { throw it }
        return matches.filter { it.songId == songId && it.matcherVersion == matcherVersion }
            .sortedWith(compareByDescending<SongMatch> { it.confidence }.thenBy { it.ref.providerId.value })
    }

    override suspend fun save(match: SongMatch): Boolean {
        failWith?.let { throw it }
        val owned = identities[match.songId] ?: return false
        if (match.ref in owned) return false
        matches.removeAll { it.songId == match.songId && it.ref.providerId == match.ref.providerId }
        matches += match
        return true
    }

    override suspend fun remove(songId: SongId, ref: ProviderRef) {
        failWith?.let { throw it }
        matches.removeAll { it.songId == songId && it.ref == ref }
    }
}
