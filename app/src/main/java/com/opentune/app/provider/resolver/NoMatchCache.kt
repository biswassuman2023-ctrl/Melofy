package com.opentune.app.provider.resolver

import com.opentune.app.domain.model.SongId
import java.time.Clock
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.toJavaDuration

/**
 * Songs whose fallback search recently ended without a confident match, so the search is not
 * repeated for [ttl]. In memory only; at most [maxEntries] songs, dropping the oldest. Only
 * genuine "no match" answers go in, never timeouts, errors or cancellations.
 */
internal class NoMatchCache(
    private val clock: Clock,
    private val ttl: Duration,
    private val maxEntries: Int,
) {
    private val until = LinkedHashMap<SongId, Instant>()

    @Synchronized
    fun contains(songId: SongId): Boolean {
        val expiry = until[songId] ?: return false
        if (clock.instant().isBefore(expiry)) return true
        until.remove(songId)
        return false
    }

    @Synchronized
    fun put(songId: SongId) {
        until.remove(songId)
        until[songId] = clock.instant().plus(ttl.toJavaDuration())
        while (until.size > maxEntries) until.remove(until.keys.first())
    }
}
