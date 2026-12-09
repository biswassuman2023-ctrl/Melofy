package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.FallbackOutcome
import com.opentune.app.domain.model.MatchMetadata
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SongMatch
import com.opentune.app.domain.model.SourceFailure
import com.opentune.app.domain.repository.SongMatchRepository
import com.opentune.app.provider.api.FallbackPlaybackCapability
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.provider.resolver.matching.TrackMatcher
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Cross-provider fallback (CLAUDE.md §8.5), after a song's own sources failed:
 *
 * 1. **Saved matches** (`song_match`, current [TrackMatcher.VERSION]) on eligible providers, in
 *    playback priority then confidence order. A saved match its provider no longer has (`NotFound`)
 *    is removed. Used for [ResolvePurpose.PLAY] and [ResolvePurpose.REFRESH].
 * 2. Only for [ResolvePurpose.PLAY] with [StreamRequest.match]: one search at a time per song
 *    ([SongLocks]); skipped while the song is in the [NoMatchCache]. Within [FallbackConfig.totalBudget]
 *    the eligible catalogues are searched ([AlternativeSourceFinder]) and each provider's accepted
 *    recording is played, in playback priority order. The first that plays is saved and returned.
 *
 * **Eligible provider (D5):** enabled for playback, opted in with [FallbackPlaybackCapability],
 * and with a catalogue provider of the same id that is enabled in the catalogue settings.
 * Catalogue search failures never change any provider's health; playing a matched recording
 * reports playback health like any other source. Cancellation is passed on and never cached.
 */
@Singleton
class CatalogMatchFallback(
    private val playbackRegistry: PlaybackProviderRegistry,
    private val catalogRegistry: ProviderRegistry,
    private val matches: SongMatchRepository,
    cache: StreamCache,
    private val clock: Clock,
    private val config: FallbackConfig,
) : MatchFallback {

    @Inject
    constructor(
        playbackRegistry: PlaybackProviderRegistry,
        catalogRegistry: ProviderRegistry,
        matches: SongMatchRepository,
        cache: StreamCache,
        clock: Clock,
    ) : this(playbackRegistry, catalogRegistry, matches, cache, clock, FallbackConfig())

    private val attempts = SourceAttempts(playbackRegistry, cache)
    private val finder = AlternativeSourceFinder(TrackMatcher(config.matchConfig), config)
    private val noMatches = NoMatchCache(clock, config.noMatchTtl, config.noMatchCacheSize)
    private val locks = SongLocks()

    override suspend fun resolve(
        request: StreamRequest,
        quality: AudioQuality,
        purpose: ResolvePurpose,
        own: OwnSourcesFailed,
    ): StreamResolution {
        val tried = own.triedRefs.toMutableSet()
        val failures = own.attempts.toMutableList()
        trySaved(request.songId, quality, tried, failures)?.let { return it }
        val match = request.match
        if (purpose == ResolvePurpose.REFRESH || match == null) return OwnSourcesFailed.unavailable(failures)
        return locks.withLock(request.songId) {
            // Another player may have searched for this song while this one waited.
            trySaved(request.songId, quality, tried, failures)
                ?: if (noMatches.contains(request.songId)) {
                    StreamResolution.Unavailable(PlaybackFailure.NoConfidentMatch(failures, emptyList(), recentlySearched = true))
                } else {
                    search(request.songId, match, quality, tried, failures)
                }
        }
    }

    /** Plays the first saved match not yet in [tried]; adds what it tries to [tried] and [failures]. */
    private suspend fun trySaved(
        songId: SongId,
        quality: AudioQuality,
        tried: MutableSet<ProviderRef>,
        failures: MutableList<SourceFailure>,
    ): StreamResolution? {
        val saved = when (val call = appResultOf { matches.matchesFor(songId, TrackMatcher.VERSION) }) {
            is AppResult.Success -> call.value
            is AppResult.Failure -> return null // storage trouble must not stop playback
        }
        val eligible = eligiblePlayback()
        val sources = saved
            .filter { it.ref !in tried }
            .mapNotNull { match -> eligible.indexOfFirst { it.id == match.ref.providerId }.takeIf { it >= 0 }?.let { it to match } }
            .filter { (index, match) -> eligible[index].canPlaySafely(match.ref) }
            .sortedWith(compareBy<Pair<Int, SongMatch>> { it.first }.thenByDescending { it.second.confidence })
        for ((index, match) in sources) {
            tried += match.ref
            when (val outcome = attempts.tryOne(eligible[index], match.ref, quality)) {
                is SourceAttempts.Outcome.Success ->
                    return StreamResolution.Resolved(match.ref, outcome.stream, ResolvedVia.Matched(match.confidence, saved = true))
                is SourceAttempts.Outcome.Failure -> {
                    failures += outcome.failure
                    if ((outcome.failure as? SourceFailure.Failed)?.error == AppError.NotFound) {
                        appResultOf { matches.remove(songId, match.ref) }
                    }
                }
            }
        }
        return null
    }

    private suspend fun search(
        songId: SongId,
        match: MatchMetadata,
        quality: AudioQuality,
        tried: Set<ProviderRef>,
        failures: List<SourceFailure>,
    ): StreamResolution {
        val targets = eligibleTargets()
        if (targets.isEmpty()) return OwnSourcesFailed.unavailable(failures)
        return withTimeoutOrNull(config.totalBudget) {
            val results = finder.search(match, targets.map { it.second }, tried)
            playFirstMatch(songId, quality, targets.map { it.first }, results, failures)
        } ?: StreamResolution.Unavailable(PlaybackFailure.FallbackTimedOut(failures))
    }

    private suspend fun playFirstMatch(
        songId: SongId,
        quality: AudioQuality,
        providers: List<PlaybackProvider>,
        results: List<AlternativeSourceFinder.Result>,
        failures: List<SourceFailure>,
    ): StreamResolution {
        val outcomes = mutableListOf<FallbackOutcome>()
        for ((provider, result) in providers.zip(results)) {
            when (result) {
                is AlternativeSourceFinder.Result.Ended -> outcomes += result.outcome
                is AlternativeSourceFinder.Result.Found -> when (val played = attempts.tryOne(provider, result.ref, quality)) {
                    is SourceAttempts.Outcome.Success -> {
                        save(songId, result.ref, result.confidence)
                        return StreamResolution.Resolved(result.ref, played.stream, ResolvedVia.Matched(result.confidence, saved = false))
                    }
                    is SourceAttempts.Outcome.Failure -> outcomes += FallbackOutcome.MatchFailed(played.failure)
                }
            }
        }
        if (outcomes.all { it.isDefinitive() }) noMatches.put(songId)
        return StreamResolution.Unavailable(PlaybackFailure.NoConfidentMatch(failures, outcomes))
    }

    private suspend fun save(songId: SongId, ref: ProviderRef, confidence: Double) {
        // A match that can't be stored still plays; it is just searched for again next time.
        appResultOf { matches.save(SongMatch(songId, ref, confidence, TrackMatcher.VERSION, clock.instant())) }
    }

    /** Enabled playback providers that opted in to fallback, in playback priority order. */
    private suspend fun eligiblePlayback(): List<PlaybackProvider> =
        playbackRegistry.enabledProviders().filter { it is FallbackPlaybackCapability }

    private suspend fun eligibleTargets(): List<Pair<PlaybackProvider, AlternativeSourceFinder.Target>> {
        val catalogs = catalogRegistry.enabledProviders().associateBy { it.id }
        return eligiblePlayback().mapNotNull { provider ->
            catalogs[provider.id]?.let { provider to AlternativeSourceFinder.Target(it) { ref -> provider.canPlaySafely(ref) } }
        }
    }

    /** Answers that won't change by asking again soon; timeouts, errors and failed plays might. */
    private fun FallbackOutcome.isDefinitive(): Boolean = when (this) {
        is FallbackOutcome.NoCandidates, is FallbackOutcome.NoConfidentCandidate, is FallbackOutcome.Ambiguous -> true
        is FallbackOutcome.SearchFailed, is FallbackOutcome.SearchTimedOut, is FallbackOutcome.MatchFailed -> false
    }
}
