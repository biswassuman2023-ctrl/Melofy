package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.FallbackOutcome
import com.opentune.app.domain.model.MatchMetadata
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SearchType
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.provider.resolver.matching.MatchCandidate
import com.opentune.app.provider.resolver.matching.MatchSelection
import com.opentune.app.provider.resolver.matching.TrackDescriptor
import com.opentune.app.provider.resolver.matching.TrackMatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Searches eligible catalogues for the same recording as [MatchMetadata] (CLAUDE.md §8.5), in
 * parallel, each within [FallbackConfig.searchBudget]. Per provider: "title first-artist" first;
 * only when that gives no usable candidate, the title alone. Up to [FallbackConfig.candidateLimit]
 * songs of the provider's own id, that it can play and that aren't already [excluded], are judged
 * by [TrackMatcher.select]. Nothing is played or saved here, and no health is reported.
 */
internal class AlternativeSourceFinder(
    private val matcher: TrackMatcher,
    private val config: FallbackConfig,
) {

    /** One catalogue to search, and whether its playback provider can play a ref. */
    class Target(val catalog: CatalogProvider, val canPlay: (ProviderRef) -> Boolean)

    sealed interface Result {
        /** A confidently matched recording on this provider. */
        data class Found(val ref: ProviderRef, val confidence: Double) : Result

        data class Ended(val outcome: FallbackOutcome) : Result
    }

    /** One result per target, in the order given. Cancellation is passed on. */
    suspend fun search(match: MatchMetadata, targets: List<Target>, excluded: Set<ProviderRef>): List<Result> {
        val source = match.toDescriptor()
        return coroutineScope {
            targets.map { target -> async { searchOne(source, match, target, excluded) } }.awaitAll()
        }
    }

    private suspend fun searchOne(
        source: TrackDescriptor,
        match: MatchMetadata,
        target: Target,
        excluded: Set<ProviderRef>,
    ): Result {
        val id = target.catalog.id
        return withTimeoutOrNull(config.searchBudget) {
            var candidates = when (val first = query(target, "${match.title} ${match.artists.first()}", excluded)) {
                is AppResult.Failure -> return@withTimeoutOrNull Result.Ended(FallbackOutcome.SearchFailed(id, first.error))
                is AppResult.Success -> first.value
            }
            if (candidates.isEmpty()) {
                candidates = when (val titleOnly = query(target, match.title, excluded)) {
                    is AppResult.Failure -> return@withTimeoutOrNull Result.Ended(FallbackOutcome.SearchFailed(id, titleOnly.error))
                    is AppResult.Success -> titleOnly.value
                }
            }
            if (candidates.isEmpty()) Result.Ended(FallbackOutcome.NoCandidates(id)) else judge(source, target, candidates)
        } ?: Result.Ended(FallbackOutcome.SearchTimedOut(id))
    }

    private suspend fun query(target: Target, text: String, excluded: Set<ProviderRef>): AppResult<List<CatalogSong>> {
        val call = appResultOf { target.catalog.search(text, setOf(SearchType.SONG), config.candidateLimit) }
        val page = when (call) {
            is AppResult.Failure -> return call
            is AppResult.Success -> call.value
        }
        return when (page) {
            is AppResult.Failure -> page
            is AppResult.Success -> AppResult.Success(
                page.value.songs
                    .filter { it.ref.providerId == target.catalog.id && it.ref !in excluded && target.canPlay(it.ref) }
                    .distinctBy { it.ref }
                    .take(config.candidateLimit),
            )
        }
    }

    private fun judge(source: TrackDescriptor, target: Target, candidates: List<CatalogSong>): Result {
        val selection = matcher.select(source, candidates.map { MatchCandidate(it.ref, it.toDescriptor()) })
        return when (selection) {
            is MatchSelection.Selected -> Result.Found(selection.key, selection.confidence)
            is MatchSelection.Ambiguous -> Result.Ended(FallbackOutcome.Ambiguous(target.catalog.id, selection.keys))
            is MatchSelection.NoMatch -> Result.Ended(
                FallbackOutcome.NoConfidentCandidate(
                    target.catalog.id,
                    selection.rejections.values.map { it.reason.name }.toSortedSet(),
                ),
            )
        }
    }
}

internal fun MatchMetadata.toDescriptor() = TrackDescriptor(title, artists, album, duration, isrc)

private fun CatalogSong.toDescriptor() = TrackDescriptor(
    title = title,
    artists = artists.map { it.name },
    album = album?.title,
    duration = duration,
    isrc = isrc,
)
