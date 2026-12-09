package com.opentune.app.domain.repository

import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SongMatch

/**
 * Accepted cross-provider matches (CLAUDE.md §8.5), stored apart from song identity.
 *
 * Rules every implementation must follow:
 * - A song has at most one match per provider; saving another match for the same provider
 *   replaces it, so there are never duplicate or conflicting matches on one provider.
 * - A match is only saved for a song id that exists in song identity, and never for a ref that
 *   already belongs to that song (that ref is played directly anyway).
 * - Song identity is never changed by anything here.
 */
interface SongMatchRepository {
    /** The song's matches made by [matcherVersion], highest confidence first, then by provider id. */
    suspend fun matchesFor(songId: SongId, matcherVersion: Int): List<SongMatch>

    /** Saves or replaces the song's match on [SongMatch.ref]'s provider. False if refused by the rules above. */
    suspend fun save(match: SongMatch): Boolean

    /** Removes the song's match if it is exactly [ref], e.g. after its provider no longer has the track. */
    suspend fun remove(songId: SongId, ref: ProviderRef)
}
