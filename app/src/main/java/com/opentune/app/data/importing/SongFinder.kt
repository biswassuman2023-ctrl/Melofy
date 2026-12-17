package com.opentune.app.data.importing

import com.opentune.app.domain.model.CatalogSearch
import com.opentune.app.domain.model.CatalogStatus
import com.opentune.app.domain.model.ImportedSong
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.repository.CatalogRepository
import com.opentune.app.provider.resolver.matching.MatchDecision
import com.opentune.app.provider.resolver.matching.TrackDescriptor
import com.opentune.app.provider.resolver.matching.TrackMatcher
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.lastOrNull

internal sealed interface Finding {
    data class Found(val song: Song) : Finding
    data object NotThere : Finding

    /** Nobody answered, so nothing is known. */
    data object NoAnswer : Finding
    data object NoSource : Finding
}

/**
 * Looks for a named song in the user's music sources, with [TrackMatcher]'s rules: the same title
 * and artist, and never a live, sped-up or other version that wasn't asked for. The file doesn't say
 * how long a song is, so its length can't be compared; each result is judged by its own.
 */
internal class SongFinder @Inject constructor(private val catalog: CatalogRepository) {

    private val matcher = TrackMatcher()

    suspend fun find(wanted: ImportedSong): Finding {
        val search = catalog.search("${wanted.title} ${wanted.artist}", setOf(SearchType.SONG)).lastOrNull() ?: return Finding.NoAnswer
        best(search, wanted)?.let { return Finding.Found(it) }
        return when {
            search.status == CatalogStatus.NO_PROVIDERS -> Finding.NoSource
            search.results.isEmpty() -> Finding.NoAnswer
            else -> Finding.NotThere
        }
    }

    /** The surest match; of equally sure ones, the source's own first. */
    private fun best(search: CatalogSearch, wanted: ImportedSong): Song? =
        search.results.flatMap { it.results.songs }
            .mapNotNull { song -> confidence(wanted, song)?.let { song to it } }
            .maxByOrNull { it.second }?.first

    private fun confidence(wanted: ImportedSong, song: Song): Double? {
        val length = song.duration ?: ANY_LENGTH
        val decision = matcher.evaluate(
            TrackDescriptor(wanted.title, listOf(wanted.artist), wanted.album, length),
            TrackDescriptor(song.title, song.artists.map { it.name }, song.album?.title, length),
        )
        return (decision as? MatchDecision.Accepted)?.confidence
    }

    private companion object {
        val ANY_LENGTH = 3.minutes
    }
}
