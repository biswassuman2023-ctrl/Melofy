package com.opentune.app.testing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.AppIcon
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.CatalogCapability
import com.opentune.app.domain.model.CatalogSearch
import com.opentune.app.domain.model.ProviderFailure
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderInfo
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.ProviderSearchResults
import com.opentune.app.domain.model.SearchResults
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.AppIconRepository
import com.opentune.app.domain.repository.CatalogRepository
import com.opentune.app.domain.repository.SearchHistoryRepository
import com.opentune.app.domain.repository.SearchedSongsRepository
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart

/** A catalogue that answers each search with whatever [answer] gives, and remembers what was asked. */
class FakeCatalogRepository : CatalogRepository {
    val searches = mutableListOf<String>()
    val suggestionsAsked = mutableListOf<String>()
    var answer: (String) -> Flow<CatalogSearch> = { flowOf(CatalogSearch(it)) }
    var suggestions: (String) -> List<String> = { emptyList() }

    override fun search(query: String, types: Set<SearchType>): Flow<CatalogSearch> =
        answer(query).onStart { synchronized(searches) { searches += query } }

    override suspend fun searchSuggestions(query: String): List<String> {
        synchronized(suggestionsAsked) { suggestionsAsked += query }
        return suggestions(query)
    }
}

/** Songs picked from Search, in memory. */
class InMemorySearchedSongs(vararg songs: Song) : SearchedSongsRepository {
    override val songs = MutableStateFlow(songs.toList())

    override suspend fun record(song: Song) {
        songs.value = listOf(song) + songs.value.filterNot { it.id == song.id }
    }

    override suspend fun remove(songId: SongId) {
        songs.value = songs.value.filterNot { it.id == songId }
    }

    override suspend fun clear() {
        songs.value = emptyList()
    }
}

class InMemoryAppIcon : AppIconRepository {
    override val icon = MutableStateFlow(AppIcon.NIGHT)

    override fun choose(icon: AppIcon) {
        this.icon.value = icon
    }

    override fun onLeft() = Unit
}

/** Recent searches kept in memory, with the rules of the real one: newest first, no repeats, at most 20. */
class InMemorySearchHistory(vararg recent: String) : SearchHistoryRepository {
    override val recentSearches = MutableStateFlow(recent.toList())

    override suspend fun record(query: String) {
        val words = query.trim()
        if (words.isEmpty()) return
        recentSearches.value = (listOf(words) + recentSearches.value.filterNot { it.equals(words, ignoreCase = true) }).take(LIMIT)
    }

    override suspend fun remove(query: String) {
        recentSearches.value = recentSearches.value - query
    }

    override suspend fun clear() {
        recentSearches.value = emptyList()
    }

    private companion object {
        const val LIMIT = 20
    }
}

/** Songs and searches for tests of Search. */
object SearchFixtures {
    val source = ProviderInfo(ProviderId("test"), "Test Music", setOf(CatalogCapability.SEARCH))
    val other = ProviderInfo(ProviderId("other"), "Other Music", setOf(CatalogCapability.SEARCH))

    fun song(id: String, title: String, artist: String? = "Low Signal", cover: String? = null) = Song(
        id = SongId(id),
        title = title,
        artists = listOfNotNull(artist).map { ArtistCredit(it) },
        album = null,
        duration = 4.minutes,
        artwork = cover?.let(::Artwork),
        refs = setOf(ProviderRef(source.id, id)),
    )

    val nightBus = song("bus", "Night Bus Home")
    val hollow = song("hollow", "Hollow", "Idris")
    val glasshouse = song("glass", "Glasshouse", "Mere")

    /** Still waiting for every source. */
    fun waiting(query: String, vararg sources: ProviderInfo = arrayOf(source)) =
        CatalogSearch(query, pending = sources.mapTo(HashSet()) { it.id })

    /** [songs] found by [from]; [failed] sources failed with [error]; [pending] are still searching. */
    fun found(
        query: String,
        vararg songs: Song,
        from: ProviderInfo = source,
        failed: List<ProviderInfo> = emptyList(),
        error: AppError = AppError.Network,
        pending: List<ProviderInfo> = emptyList(),
    ) = CatalogSearch(
        query = query,
        results = listOf(ProviderSearchResults(from, SearchResults(songs = songs.toList()))),
        failures = failed.map { ProviderFailure(it, error) },
        pending = pending.mapTo(HashSet()) { it.id },
    )

    /** Every source in [failed] failed with [error]. */
    fun failed(query: String, error: AppError, vararg failed: ProviderInfo = arrayOf(source)) =
        CatalogSearch(query, failures = failed.map { ProviderFailure(it, error) })

    /** No source is turned on. */
    fun noSources(query: String) = CatalogSearch(query)
}
