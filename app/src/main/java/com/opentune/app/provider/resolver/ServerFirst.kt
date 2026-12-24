package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.FallbackOutcome
import com.opentune.app.domain.model.MatchMetadata
import com.opentune.app.domain.model.OWN_SERVER
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SongMatch
import com.opentune.app.domain.model.SourceFailure
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import com.opentune.app.domain.repository.SongMatchRepository
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.provider.resolver.matching.TrackMatcher
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** A source the user would rather hear a song from, asked before the song's own. */
interface PreferredSource {
    /**
     * [request]'s song from the preferred source, or null to play it as always: because nothing is
     * preferred, it isn't there, nothing there is surely the same recording, or it takes too long.
     */
    suspend fun find(request: StreamRequest, quality: AudioQuality): StreamResolution.Resolved?

    /** The rest of a song that already plays from [ref], whatever the preference says by now. */
    suspend fun again(ref: ProviderRef, quality: AudioQuality): StreamResolution

    /** [ref] was found but couldn't be opened. [away]: the source didn't answer, rather than refuse this song. */
    fun failed(songId: SongId, ref: ProviderRef, away: Boolean)

    object None : PreferredSource {
        override suspend fun find(request: StreamRequest, quality: AudioQuality): StreamResolution.Resolved? = null
        override suspend fun again(ref: ProviderRef, quality: AudioQuality): StreamResolution = error("Nothing is preferred")
        override fun failed(songId: SongId, ref: ProviderRef, away: Boolean) = Unit
    }
}

/**
 * "Prefer my music server when available" (CLAUDE.md §7.24). Off by default, and then this asks
 * nobody anything.
 *
 * The song's own server ref is used if it has one, then a match saved earlier, then one search of
 * the server, judged by [TrackMatcher]: the same rules as the fallback, so a live version, a remix, a
 * song of another length or two that fit equally well are never taken. All of it gets [BUDGET],
 * because the user is waiting; a server that doesn't answer isn't asked again for [AWAY].
 */
@Singleton
class ServerFirst @Inject constructor(
    private val settings: PlaybackSettingsRepository,
    private val playback: PlaybackProviderRegistry,
    private val catalogs: ProviderRegistry,
    private val matches: SongMatchRepository,
    private val cache: StreamCache,
    private val clock: Clock,
) : PreferredSource {

    private val config = FallbackConfig(totalBudget = BUDGET, searchBudget = BUDGET)
    private val attempts = SourceAttempts(playback, cache)
    private val finder = AlternativeSourceFinder(TrackMatcher(config.matchConfig), config)
    private val notThere = NoMatchCache(clock, config.noMatchTtl, config.noMatchCacheSize)
    private val locks = SongLocks()
    @Volatile private var awayUntil: Instant? = null

    override suspend fun find(request: StreamRequest, quality: AudioQuality): StreamResolution.Resolved? {
        if (!settings.settings.first().preferOwnServer) return null
        val server = server() ?: return null
        if (notThere.contains(request.songId) || isAway()) return null
        var answered = false
        val found = withTimeoutOrNull(BUDGET) {
            locks.withLock(request.songId) { known(request, server, quality) ?: search(request, server, quality) }.also { answered = true }
        }
        if (!answered) away()
        return found
    }

    override suspend fun again(ref: ProviderRef, quality: AudioQuality): StreamResolution {
        val server = server() ?: return OwnSourcesFailed.unavailable(listOf(SourceFailure.Failed(ref, AppError.Network)))
        return when (val outcome = attempts.tryOne(server, ref, quality)) {
            is SourceAttempts.Outcome.Success -> StreamResolution.Resolved(ref, outcome.stream, ResolvedVia.Preferred)
            is SourceAttempts.Outcome.Failure -> OwnSourcesFailed.unavailable(listOf(outcome.failure))
        }
    }

    override fun failed(songId: SongId, ref: ProviderRef, away: Boolean) {
        cache.invalidate(ref)
        if (away) away() else notThere.put(songId)
    }

    /** Its own ref, or the recording found on an earlier play. */
    private suspend fun known(request: StreamRequest, server: PlaybackProvider, quality: AudioQuality): StreamResolution.Resolved? {
        val own = request.refs.filter { it.providerId == OWN_SERVER }
        // Storage trouble must not stop playback.
        val saved = (appResultOf { matches.matchesFor(request.songId, TrackMatcher.VERSION) } as? AppResult.Success)?.value.orEmpty()
            .map { it.ref }.filter { it.providerId == OWN_SERVER && it !in own }
        for (ref in (own + saved).filter { server.canPlaySafely(it) }) {
            play(server, ref, quality)?.let { return it }
            if (isAway()) return null
            // It is gone, or belongs to another server.
            if (ref in saved) appResultOf { matches.remove(request.songId, ref) }
        }
        return null
    }

    private suspend fun search(request: StreamRequest, server: PlaybackProvider, quality: AudioQuality): StreamResolution.Resolved? {
        val match: MatchMetadata = request.match ?: return null
        if (isAway()) return null
        val catalog = catalogs.enabledProviders().firstOrNull { it.id == OWN_SERVER } ?: return null
        val target = AlternativeSourceFinder.Target(catalog) { server.canPlaySafely(it) }
        return when (val result = finder.search(match, listOf(target), request.refs.toSet()).single()) {
            is AlternativeSourceFinder.Result.Found -> play(server, result.ref, quality)?.also {
                appResultOf { matches.save(SongMatch(request.songId, result.ref, result.confidence, TrackMatcher.VERSION, clock.instant())) }
            }
            is AlternativeSourceFinder.Result.Ended -> {
                when (val outcome = result.outcome) {
                    is FallbackOutcome.SearchFailed -> if (outcome.error == AppError.Network) away()
                    is FallbackOutcome.SearchTimedOut -> away()
                    else -> notThere.put(request.songId)
                }
                null
            }
        }
    }

    private suspend fun play(server: PlaybackProvider, ref: ProviderRef, quality: AudioQuality): StreamResolution.Resolved? =
        when (val outcome = attempts.tryOne(server, ref, quality)) {
            is SourceAttempts.Outcome.Success -> StreamResolution.Resolved(ref, outcome.stream, ResolvedVia.Preferred)
            is SourceAttempts.Outcome.Failure -> {
                if (outcome.failure !is SourceFailure.Failed || outcome.failure.error == AppError.Network) away()
                null
            }
        }

    /** The server, when it is signed in to and used for playing. */
    private suspend fun server(): PlaybackProvider? = playback.enabledProviders().firstOrNull { it.id == OWN_SERVER }

    private fun isAway() = awayUntil?.isAfter(clock.instant()) == true

    private fun away() {
        awayUntil = clock.instant() + AWAY.toJavaDuration()
    }

    private companion object {
        val BUDGET = 5.seconds
        val AWAY = 60.seconds
    }
}
