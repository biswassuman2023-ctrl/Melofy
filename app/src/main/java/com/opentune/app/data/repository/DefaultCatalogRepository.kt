package com.opentune.app.data.repository

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.CatalogSearch
import com.opentune.app.domain.model.ProviderFailure
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSearchResults
import com.opentune.app.domain.model.SearchResults
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.repository.CatalogRepository
import com.opentune.app.domain.repository.SongIdentityRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.SearchSuggestionsCapability
import com.opentune.app.provider.api.info
import com.opentune.app.provider.registry.ProviderRegistry
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class DefaultCatalogRepository @Inject constructor(
    private val registry: ProviderRegistry,
    private val identity: SongIdentityRepository,
) : CatalogRepository {

    override fun search(query: String, types: Set<SearchType>): Flow<CatalogSearch> {
        require(types.isNotEmpty()) { "At least one search type is required" }
        return searchAll(query.trim(), types)
    }

    private fun searchAll(trimmed: String, types: Set<SearchType>) = channelFlow {
        val providers = if (trimmed.isEmpty()) emptyList() else registry.enabledProviders()
        var state = CatalogSearch(query = trimmed, pending = providers.map { it.id }.toSet())
        send(state)
        if (providers.isEmpty()) return@channelFlow

        val outcomes = Channel<Pair<CatalogProvider, AppResult<SearchResults>>>(Channel.UNLIMITED)
        providers.forEach { provider ->
            launch { outcomes.send(provider to searchProvider(provider, trimmed, types)) }
        }
        val priority = providers.withIndex().associate { (index, provider) -> provider.id to index }
        repeat(providers.size) {
            val (provider, result) = outcomes.receive()
            reportHealth(provider, result)
            state = state.withOutcome(provider, result, priority)
            send(state)
        }
    }

    override suspend fun searchSuggestions(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return coroutineScope {
            registry.enabledProvidersWith<SearchSuggestionsCapability>()
                .map { provider -> async { suggestionsFrom(provider, trimmed) } }
                .awaitAll()
                .flatten()
                .distinctBy { it.lowercase() }
                .take(MAX_SUGGESTIONS)
        }
    }

    private suspend fun searchProvider(
        provider: CatalogProvider,
        query: String,
        types: Set<SearchType>,
    ): AppResult<SearchResults> {
        val page = withTimeoutOrNull(PROVIDER_TIMEOUT) {
            appResultOf { provider.search(query, types, RESULTS_PER_TYPE) }.flatten()
        } ?: return AppResult.Failure(AppError.Network)
        return when (page) {
            is AppResult.Failure -> page
            is AppResult.Success -> appResultOf { page.value.toSearchResults(types) }
        }
    }

    /** Assigns Melofy song ids and drops any type the caller did not ask for. */
    private suspend fun CatalogSearchPage.toSearchResults(types: Set<SearchType>): SearchResults {
        val wantedSongs = if (SearchType.SONG in types) songs else emptyList()
        val ids = identity.songIdsFor(wantedSongs.map { it.ref })
        return SearchResults(
            songs = wantedSongs.map { it.toSong(ids.getValue(it.ref)) },
            artists = if (SearchType.ARTIST in types) artists else emptyList(),
            albums = if (SearchType.ALBUM in types) albums else emptyList(),
            playlists = if (SearchType.PLAYLIST in types) playlists else emptyList(),
        )
    }

    private suspend fun suggestionsFrom(provider: SearchSuggestionsCapability, query: String): List<String> {
        val result = withTimeoutOrNull(PROVIDER_TIMEOUT) {
            appResultOf { provider.searchSuggestions(query) }.flatten()
        }
        return if (result is AppResult.Success) result.value else emptyList()
    }

    private fun reportHealth(provider: CatalogProvider, result: AppResult<*>) {
        val health = when (result) {
            is AppResult.Success -> ProviderHealth.Available
            is AppResult.Failure -> ProviderHealth.Degraded(result.error.toString())
        }
        registry.reportHealth(provider.id, health)
    }

    private fun CatalogSearch.withOutcome(
        provider: CatalogProvider,
        result: AppResult<SearchResults>,
        priority: Map<ProviderId, Int>,
    ): CatalogSearch = when (result) {
        is AppResult.Success -> copy(
            results = (results + ProviderSearchResults(provider.info, result.value))
                .sortedBy { priority.getValue(it.provider.id) },
            pending = pending - provider.id,
        )
        is AppResult.Failure -> copy(
            failures = (failures + ProviderFailure(provider.info, result.error))
                .sortedBy { priority.getValue(it.provider.id) },
            pending = pending - provider.id,
        )
    }

    private fun <T> AppResult<AppResult<T>>.flatten(): AppResult<T> = when (this) {
        is AppResult.Success -> value
        is AppResult.Failure -> this
    }

    private companion object {
        val PROVIDER_TIMEOUT = 10.seconds
        const val RESULTS_PER_TYPE = 20
        const val MAX_SUGGESTIONS = 10
    }
}
