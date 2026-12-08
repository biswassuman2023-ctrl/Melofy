package com.opentune.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.opentune.app.data.local.entity.SearchHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
abstract class SearchHistoryDao {

    /** Most recent first. */
    @Query("SELECT * FROM search_history ORDER BY searched_at DESC LIMIT :limit")
    abstract fun observeRecent(limit: Int): Flow<List<SearchHistoryEntity>>

    @Upsert
    abstract suspend fun upsert(entity: SearchHistoryEntity)

    @Query(
        "DELETE FROM search_history WHERE normalized_query NOT IN " +
            "(SELECT normalized_query FROM search_history ORDER BY searched_at DESC LIMIT :keep)",
    )
    abstract suspend fun trimTo(keep: Int)

    @Query("DELETE FROM search_history WHERE normalized_query = :normalizedQuery")
    abstract suspend fun delete(normalizedQuery: String)

    @Query("DELETE FROM search_history")
    abstract suspend fun clear()

    /** Saves [entity] and keeps only the [keep] most recent entries. */
    @Transaction
    open suspend fun record(entity: SearchHistoryEntity, keep: Int) {
        upsert(entity)
        trimTo(keep)
    }
}
