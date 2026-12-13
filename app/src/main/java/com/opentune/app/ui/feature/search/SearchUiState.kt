package com.opentune.app.ui.feature.search

import androidx.compose.runtime.Immutable
import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.CatalogSearch
import com.opentune.app.domain.model.CatalogStatus
import com.opentune.app.domain.model.Song
import com.opentune.app.ui.light.CoverLight

/** What Search shows: the words in the field, and what lies under it. */
@Immutable
data class SearchUiState(
    val query: String = "",
    /** Null until the recent searches have been read, so the first visit doesn't flash. */
    val stage: SearchStage? = null,
)

/** The states Search can be in. */
@Immutable
sealed interface SearchStage {
    /** Nothing typed. An empty [recent] is the first visit. */
    data class Resting(val recent: List<String>) : SearchStage

    /** Words typed but not searched for yet. */
    data class Typing(val suggestions: List<String>) : SearchStage

    /** Searching, and nothing has come back yet. */
    data object Loading : SearchStage

    /**
     * Songs found. [missing] when a source failed while another answered. Songs that arrive later
     * are added at the end, so the rows already shown never move.
     */
    data class Results(val songs: List<Song>, val missing: Boolean) : SearchStage

    /** Every source answered, and none had the song. */
    data object NoMatch : SearchStage

    /** Every source failed. */
    data class Failed(val reason: FailReason, val sources: List<String>) : SearchStage

    /** No source is turned on for search. */
    data object SourcesOff : SearchStage
}

enum class FailReason {
    /** No connection, or a source took too long. */
    NETWORK,

    /** A source answered, with an error. */
    SOURCE,
}

/**
 * The next stage for [search], keeping the order of the songs [before] showed. Only songs are
 * shown: Melofy's one source finds nothing else.
 */
internal fun stageOf(search: CatalogSearch, before: SearchStage?): SearchStage = when (search.status) {
    CatalogStatus.NO_PROVIDERS -> SearchStage.SourcesOff
    CatalogStatus.LOADING -> SearchStage.Loading
    CatalogStatus.FAILED -> SearchStage.Failed(
        reason = if (search.failures.all { it.error == AppError.Network }) FailReason.NETWORK else FailReason.SOURCE,
        sources = search.failures.map { it.provider.displayName },
    )
    CatalogStatus.EMPTY, CatalogStatus.SUCCESS, CatalogStatus.PARTIAL -> {
        val found = search.results.flatMap { it.results.songs }
        val songs = (before as? SearchStage.Results)?.songs.orEmpty().keptBefore(found)
        when {
            songs.isNotEmpty() -> SearchStage.Results(songs, missing = search.failures.isNotEmpty())
            !search.isComplete -> SearchStage.Loading
            search.failures.isNotEmpty() -> stageOf(search.copy(results = emptyList()), null)
            else -> SearchStage.NoMatch
        }
    }
}

/** [shown] in the order they are, then whatever of [found] is new, each song once. */
private fun List<Song>.keptBefore(found: List<Song>): List<Song> {
    val ids = mapTo(HashSet()) { it.id }
    return this + found.filter { ids.add(it.id) }
}

/** The artists' names as one line, or null when there are none. */
/** The light of [coverUrl], the top result's cover, loaded for its glass alone. */
data class TopLight(val coverUrl: String, val light: CoverLight)

val Song.artistLine: String?
    get() = artists.joinToString(", ") { it.name }.ifBlank { null }
