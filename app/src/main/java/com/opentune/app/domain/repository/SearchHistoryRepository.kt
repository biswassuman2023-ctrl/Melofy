package com.opentune.app.domain.repository

import kotlinx.coroutines.flow.Flow

/** The user's recent search queries, most recent first. Duplicates differ only by case/space. */
interface SearchHistoryRepository {
    val recentSearches: Flow<List<String>>

    /** Saves [query] as the most recent search. Blank queries are ignored. */
    suspend fun record(query: String)

    suspend fun remove(query: String)

    suspend fun clear()
}
