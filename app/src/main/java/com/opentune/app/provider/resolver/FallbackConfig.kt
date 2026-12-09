package com.opentune.app.provider.resolver

import com.opentune.app.provider.resolver.matching.MatchConfig
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Internal fallback settings (D9, provisional). Not user settings: tests pass their own values.
 *
 * - [totalBudget]: the whole search-and-play of matched recordings for one song.
 * - [searchBudget]: one provider's catalogue search (both queries).
 * - [candidateLimit]: search results compared per provider and query.
 * - [noMatchTtl] / [noMatchCacheSize]: how long, and for how many songs, a search that found
 *   no confident match is remembered so it isn't repeated.
 */
data class FallbackConfig(
    val totalBudget: Duration = 20.seconds,
    val searchBudget: Duration = 8.seconds,
    val candidateLimit: Int = 10,
    val noMatchTtl: Duration = 30.minutes,
    val noMatchCacheSize: Int = 500,
    val matchConfig: MatchConfig = MatchConfig(),
) {
    init {
        require(totalBudget.isPositive() && searchBudget.isPositive()) { "Budgets must be positive" }
        require(searchBudget <= totalBudget) { "The search budget must fit in the total budget" }
        require(candidateLimit in 1..50) { "candidateLimit must be 1..50" }
        require(noMatchTtl.isPositive() && noMatchCacheSize > 0) { "The no-match cache needs a positive size and lifetime" }
    }
}
