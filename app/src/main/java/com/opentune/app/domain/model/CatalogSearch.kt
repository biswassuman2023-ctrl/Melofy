package com.opentune.app.domain.model

import com.opentune.app.core.common.result.AppError

/** Results one provider returned for a search. */
data class ProviderSearchResults(
    val provider: ProviderInfo,
    val results: SearchResults,
)

/** A provider that could not answer a search. */
data class ProviderFailure(
    val provider: ProviderInfo,
    val error: AppError,
)

/**
 * Progressive state of a search across all enabled providers.
 * [results] and [failures] are in provider priority order; [pending] are still running.
 */
data class CatalogSearch(
    val query: String,
    val results: List<ProviderSearchResults> = emptyList(),
    val failures: List<ProviderFailure> = emptyList(),
    val pending: Set<ProviderId> = emptySet(),
) {
    val isComplete: Boolean get() = pending.isEmpty()

    val hasResults: Boolean get() = results.any { !it.results.isEmpty }

    val status: CatalogStatus
        get() = when {
            query.isBlank() -> CatalogStatus.EMPTY
            results.isEmpty() && failures.isEmpty() && pending.isEmpty() -> CatalogStatus.NO_PROVIDERS
            hasResults && failures.isEmpty() -> CatalogStatus.SUCCESS
            hasResults -> CatalogStatus.PARTIAL
            !isComplete -> CatalogStatus.LOADING
            failures.isEmpty() -> CatalogStatus.EMPTY
            else -> CatalogStatus.FAILED
        }
}

/**
 * Summary a screen can switch on. SUCCESS and PARTIAL may still be updating while
 * [CatalogSearch.isComplete] is false.
 */
enum class CatalogStatus {
    /** No enabled provider can answer. */
    NO_PROVIDERS,

    /** Waiting for the first results. */
    LOADING,

    /** Every provider answered and nothing matched (or the query was blank). */
    EMPTY,

    /** Results found and no provider failed. */
    SUCCESS,

    /** Results found, but at least one provider failed. */
    PARTIAL,

    /** Every provider failed. */
    FAILED,
}
