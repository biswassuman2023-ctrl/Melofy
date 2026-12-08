package com.opentune.app.provider.api

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.CatalogCapability
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderInfo
import com.opentune.app.domain.model.SearchType

/**
 * A source of catalogue metadata (search, browsing). It never supplies playable audio:
 * playback is a separate contract (Phase 3), and metadata access does not imply
 * permission to play.
 *
 * Every provider supports search. Optional operations are separate capability interfaces
 * (e.g. [SearchSuggestionsCapability]) that a provider implements only if it really
 * supports them; see [capabilities].
 */
interface CatalogProvider {
    /** Stable id, also used as a persistence key. Never change it after release. */
    val id: ProviderId

    /** Human-readable name, e.g. for settings and attribution. */
    val displayName: String

    /** Cheap reachability check. Implementations must not throw. */
    suspend fun checkHealth(): ProviderHealth

    /**
     * Searches the catalogue. Returns only the requested [types]; [limit] applies per type.
     * Songs come back without Melofy ids: the app assigns them.
     */
    suspend fun search(query: String, types: Set<SearchType>, limit: Int): AppResult<CatalogSearchPage>
}

/** Optional: suggestions while the user is typing a search query. */
interface SearchSuggestionsCapability {
    suspend fun searchSuggestions(query: String): AppResult<List<String>>
}

/** Capabilities derived from the interfaces a provider implements, so they cannot drift apart. */
val CatalogProvider.capabilities: Set<CatalogCapability>
    get() = buildSet {
        add(CatalogCapability.SEARCH)
        if (this@capabilities is SearchSuggestionsCapability) add(CatalogCapability.SEARCH_SUGGESTIONS)
    }

val CatalogProvider.info: ProviderInfo
    get() = ProviderInfo(id = id, displayName = displayName, capabilities = capabilities)
