package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One recent search. [normalizedQuery] (trimmed, lowercase) is the key, so searching
 * "Blue" after "blue " updates one row instead of adding a duplicate.
 */
@Entity(
    tableName = "search_history",
    indices = [Index("searched_at")],
)
data class SearchHistoryEntity(
    @PrimaryKey @ColumnInfo(name = "normalized_query") val normalizedQuery: String,
    @ColumnInfo(name = "query") val query: String,
    @ColumnInfo(name = "searched_at") val searchedAtEpochMillis: Long,
)
