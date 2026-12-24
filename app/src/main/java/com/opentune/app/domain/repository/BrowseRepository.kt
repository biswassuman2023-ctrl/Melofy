package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.BrowseFeed
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionPage
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.model.MoodCategory
import kotlinx.coroutines.flow.Flow

/**
 * What the catalogue offers to browse: new releases, mixes, moods and genres, and the songs of an
 * album or playlist. Each answer is kept while the app runs, so going back and forth asks nothing
 * again. Nothing here plays.
 */
interface BrowseRepository {
    /** New albums, videos and featured mixes. The first collector asks the catalogue; later ones share it. */
    val feed: Flow<Browsed<BrowseFeed>>

    /** The moods and genres. The first collector asks the catalogue. */
    val moods: Flow<Browsed<List<MoodCategory>>>

    /** Asks again for whatever failed. */
    fun retry()

    /** The shelves of playlists behind one mood or genre. */
    suspend fun mood(ref: CollectionRef): AppResult<List<BrowseShelf>>

    /** An album or playlist with its songs, each with its Melofy id. */
    suspend fun collection(ref: CollectionRef): AppResult<CollectionPage>
}

/** One answer to browse, while it is being asked and once it has come. */
sealed interface Browsed<out T> {
    data object Loading : Browsed<Nothing>
    data class Ready<T>(val value: T) : Browsed<T>
    data class Missing(val why: DiscoveryGap) : Browsed<Nothing>
}
