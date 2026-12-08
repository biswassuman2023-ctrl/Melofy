package com.opentune.app.data.repository

import com.opentune.app.data.local.dao.SearchHistoryDao
import com.opentune.app.data.local.entity.SearchHistoryEntity
import com.opentune.app.domain.repository.SearchHistoryRepository
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomSearchHistoryRepository @Inject constructor(
    private val dao: SearchHistoryDao,
    private val clock: Clock,
) : SearchHistoryRepository {

    override val recentSearches: Flow<List<String>> =
        dao.observeRecent(MAX_ENTRIES).map { rows -> rows.map { it.query } }

    override suspend fun record(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val entity = SearchHistoryEntity(
            normalizedQuery = normalize(trimmed),
            query = trimmed,
            searchedAtEpochMillis = clock.millis(),
        )
        dao.record(entity, keep = MAX_ENTRIES)
    }

    override suspend fun remove(query: String) = dao.delete(normalize(query))

    override suspend fun clear() = dao.clear()

    private fun normalize(query: String) = query.trim().lowercase()

    companion object {
        const val MAX_ENTRIES = 20
    }
}
