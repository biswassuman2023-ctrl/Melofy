package com.opentune.app.domain.repository

import com.opentune.app.domain.model.CatalogSearch
import com.opentune.app.domain.model.SearchType
import kotlinx.coroutines.flow.Flow

/**
 * Provider-independent access to music catalogue data. Implementations coordinate all
 * enabled catalogue providers and return normalized domain models only.
 *
 * Browsing operations (home, artist, album, playlist) will be added here together with
 * the matching provider capability interfaces, when the first provider supports them.
 */
interface CatalogRepository {
    /**
     * Searches every enabled provider in parallel. Emits a new [CatalogSearch] each time a
     * provider answers, fails or times out, and completes once all have finished.
     */
    fun search(query: String, types: Set<SearchType> = SearchType.entries.toSet()): Flow<CatalogSearch>

    /**
     * Best-effort typing suggestions from providers that support them, merged in priority
     * order without duplicates. Failures are ignored; returns an empty list if none answer.
     */
    suspend fun searchSuggestions(query: String): List<String>
}
