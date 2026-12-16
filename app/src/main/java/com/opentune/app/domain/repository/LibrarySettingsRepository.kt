package com.opentune.app.domain.repository

import com.opentune.app.domain.model.FavouritesSort
import kotlinx.coroutines.flow.Flow

/** Whether Melofy remembers what is played. On unless the user turns it off. */
interface HistorySettingRepository {
    val rememberPlays: Flow<Boolean>
    suspend fun setRememberPlays(enabled: Boolean)
}

/** How the library's lists were last shown. */
interface LibraryViewRepository {
    val favouritesSort: Flow<FavouritesSort>
    suspend fun setFavouritesSort(sort: FavouritesSort)
}
