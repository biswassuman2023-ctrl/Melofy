package com.opentune.app.provider.api

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionCard
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodCategory

/**
 * Optional: a catalogue that has pages to browse, as well as search: new releases, featured mixes,
 * moods and genres, and the songs of an album or playlist. Every call is one request the user's own
 * screen asked for; none plays anything.
 */
interface BrowseCapability {
    /** New albums and singles, and new music videos. */
    suspend fun releases(): AppResult<CatalogReleases>

    /** The source's own featured shelves of playlists and mixes. */
    suspend fun featured(): AppResult<List<BrowseShelf>>

    /** The moods and genres the source offers. */
    suspend fun moods(): AppResult<List<MoodCategory>>

    /** The shelves of playlists behind one mood or genre. */
    suspend fun mood(ref: CollectionRef): AppResult<List<BrowseShelf>>

    /** An album's or playlist's songs, in order. `NotFound` when it isn't there any more. */
    suspend fun collection(ref: CollectionRef): AppResult<CatalogCollection>
}

data class CatalogReleases(
    val albums: List<CollectionCard> = emptyList(),
    /** Music videos: songs whose source is a video. */
    val videos: List<CatalogSong> = emptyList(),
)

data class CatalogCollection(
    val card: CollectionCard,
    val songs: List<CatalogSong>,
    val detail: String?,
)
