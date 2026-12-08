package com.opentune.app.testing

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SearchType
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.SearchSuggestionsCapability
import kotlin.time.Duration
import kotlinx.coroutines.delay

/** Configurable provider for tests. Supports search only. */
open class FakeCatalogProvider(
    id: String,
    override val displayName: String = id.replaceFirstChar { it.uppercase() },
    var searchResult: AppResult<CatalogSearchPage> = AppResult.Success(CatalogSearchPage()),
    var health: ProviderHealth = ProviderHealth.Available,
    var searchDelay: Duration = Duration.ZERO,
) : CatalogProvider {
    override val id = ProviderId(id)
    val searchCalls = mutableListOf<Pair<String, Set<SearchType>>>()

    override suspend fun checkHealth(): ProviderHealth = health

    override suspend fun search(
        query: String,
        types: Set<SearchType>,
        limit: Int,
    ): AppResult<CatalogSearchPage> {
        searchCalls += query to types
        delay(searchDelay)
        return searchResult
    }
}

/** Fake provider that also supports search suggestions. */
class FakeSuggestingCatalogProvider(
    id: String,
    var suggestions: AppResult<List<String>> = AppResult.Success(emptyList()),
) : FakeCatalogProvider(id), SearchSuggestionsCapability {
    override suspend fun searchSuggestions(query: String): AppResult<List<String>> = suggestions
}
