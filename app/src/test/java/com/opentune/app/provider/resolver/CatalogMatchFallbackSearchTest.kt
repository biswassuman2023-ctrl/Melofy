package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.FallbackOutcome
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.model.SourceFailure
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.resolver.matching.TrackMatcher
import com.opentune.app.testing.FakeFallbackPlaybackProvider
import com.opentune.app.testing.ref
import com.opentune.app.testing.streamFor
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogMatchFallbackSearchTest {

    private val alpha = FallbackSong.alpha()
    private val beta = FakeFallbackPlaybackProvider("beta")
    private val betaSong = ref("beta", "b1")
    private val ownFailure = SourceFailure.Failed(FallbackSong.ownRef, AppError.NotFound)

    @Test
    fun `a song whose own source plays never searches`() = runTest {
        alpha.defaultResult = { AppResult.Success(streamFor(it)) }
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        assertEquals(StreamResolution.Resolved(FallbackSong.ownRef, streamFor(FallbackSong.ownRef)), rig.play())
        assertTrue(catalog.queries.isEmpty())
    }

    @Test
    fun `when its own source fails the same recording on another provider plays and is saved`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        val result = rig.play()

        assertEquals(StreamResolution.Resolved(betaSong, streamFor(betaSong), ResolvedVia.Matched(1.0, saved = false)), result)
        assertEquals(listOf("Hold On Ada Lane"), catalog.queries)
        val saved = rig.matches.matches.single()
        assertEquals(betaSong, saved.ref)
        assertEquals(TrackMatcher.VERSION, saved.matcherVersion)
        assertEquals(rig.clock.now, saved.matchedAt)
    }

    @Test
    fun `the title alone is searched when title and artist find nothing usable`() = runTest {
        val catalog = ScriptedCatalog("beta", answer = { query ->
            val songs = if (query == "Hold On") listOf(FallbackSong.same(betaSong)) else listOf(FallbackSong.same(ref("other", "o1")))
            AppResult.Success(CatalogSearchPage(songs = songs))
        })
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        val result = rig.play()

        assertEquals(betaSong, (result as StreamResolution.Resolved).ref)
        assertEquals(listOf("Hold On Ada Lane", "Hold On"), catalog.queries)
    }

    @Test
    fun `refs the song already tried are never candidates`() = runTest {
        val ownBeta = ref("beta", "b-own")
        beta.base.enqueue(AppResult.Failure(AppError.NotFound))
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(ownBeta), FallbackSong.same(betaSong))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))
        val request = FallbackSong.request.copy(refs = listOf(FallbackSong.ownRef, ownBeta))

        // Without the exclusion the two identical candidates would be ambiguous.
        assertEquals(betaSong, (rig.play(request) as StreamResolution.Resolved).ref)
    }

    @Test
    fun `only the first candidates up to the limit are compared`() = runTest {
        val others = (1..5).map { FallbackSong.same(ref("beta", "x$it"), title = "Something Else $it") }
        val catalog = ScriptedCatalog.answering("beta", *(others + FallbackSong.same(betaSong)).toTypedArray())
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog), config = FallbackConfig(candidateLimit = 3))

        val failure = (rig.play() as StreamResolution.Unavailable).failure as PlaybackFailure.NoConfidentMatch

        assertTrue(failure.outcomes.single() is FallbackOutcome.NoConfidentCandidate)
        assertEquals(listOf(3), catalog.limits) // candidates were found, so no title-only query
    }

    @Test
    fun `two equally good recordings are ambiguous and neither plays`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong), FallbackSong.same(ref("beta", "b2")))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        val failure = (rig.play() as StreamResolution.Unavailable).failure as PlaybackFailure.NoConfidentMatch

        assertEquals(listOf(ownFailure), failure.attempts)
        assertTrue(failure.outcomes.single() is FallbackOutcome.Ambiguous)
        assertTrue(beta.base.resolveCalls.isEmpty())
        assertTrue(rig.matches.matches.isEmpty())
    }

    @Test
    fun `a different version is rejected, reported with the matcher's reason and remembered for 30 minutes`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong, title = "Hold On (Live)"))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        val first = (rig.play() as StreamResolution.Unavailable).failure as PlaybackFailure.NoConfidentMatch
        assertEquals(FallbackOutcome.NoConfidentCandidate(beta.id, setOf("VERSION_MISMATCH")), first.outcomes.single())
        val queriesAfterFirst = catalog.queries.size

        rig.clock.advance(29.minutes)
        assertEquals(
            StreamResolution.Unavailable(PlaybackFailure.NoConfidentMatch(listOf(ownFailure), emptyList(), recentlySearched = true)),
            rig.play(),
        )
        assertEquals(queriesAfterFirst, catalog.queries.size)

        rig.clock.advance(2.minutes)
        rig.play()
        assertEquals(queriesAfterFirst * 2, catalog.queries.size)
        assertTrue(beta.base.resolveCalls.isEmpty())
    }

    @Test
    fun `a failed search is reported, not remembered, and changes no health`() = runTest {
        val catalog = ScriptedCatalog("beta", answer = { AppResult.Failure(AppError.Network) })
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        val failure = (rig.play() as StreamResolution.Unavailable).failure as PlaybackFailure.NoConfidentMatch
        assertEquals(listOf(FallbackOutcome.SearchFailed(beta.id, AppError.Network)), failure.outcomes)

        rig.play()
        assertEquals(2, catalog.queries.size)
        assertEquals(ProviderHealth.Unknown, rig.catalogRegistry.providers.first().single().health)
        assertEquals(ProviderHealth.Unknown, rig.playbackRegistry.providers.first().single { it.id == beta.id }.health)
    }

    @Test
    fun `a search that throws counts as failed`() = runTest {
        val catalog = ScriptedCatalog("beta", answer = { error("boom") })
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        val failure = (rig.play() as StreamResolution.Unavailable).failure as PlaybackFailure.NoConfidentMatch

        assertTrue((failure.outcomes.single() as FallbackOutcome.SearchFailed).error is AppError.Unexpected)
    }

    @Test
    fun `a slow catalogue times out after the search budget and is not remembered`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong)).apply { searchDelay = 30.seconds }
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        val failure = (rig.play() as StreamResolution.Unavailable).failure as PlaybackFailure.NoConfidentMatch

        assertEquals(listOf(FallbackOutcome.SearchTimedOut(beta.id)), failure.outcomes)
        assertEquals(8.seconds.inWholeMilliseconds, currentTime)
        rig.play()
        assertEquals(2, catalog.queries.size)
    }

    @Test
    fun `the whole fallback stops at its total budget`() = runTest {
        beta.base.resolveDelay = 9.seconds
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong)).apply { searchDelay = 3.seconds }
        val config = FallbackConfig(totalBudget = 10.seconds, searchBudget = 8.seconds)
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog), config = config)

        assertEquals(StreamResolution.Unavailable(PlaybackFailure.FallbackTimedOut(listOf(ownFailure))), rig.play())
        assertEquals(10.seconds.inWholeMilliseconds, currentTime)
        assertTrue(rig.matches.matches.isEmpty())
    }

    @Test
    fun `an accepted recording that fails to play is reported and the next provider's is tried`() = runTest {
        val gamma = FakeFallbackPlaybackProvider("gamma")
        val gammaSong = ref("gamma", "g1")
        beta.base.defaultResult = { AppResult.Failure(AppError.Network) }
        val catalogs = listOf(
            ScriptedCatalog.answering("beta", FallbackSong.same(betaSong)),
            ScriptedCatalog.answering("gamma", FallbackSong.same(gammaSong)),
        )
        val rig = FallbackTestRig(
            listOf(alpha, beta, gamma), catalogs,
            playbackSettings = mapOf(beta.id to ProviderSetting(enabled = true, priority = 1)),
        )

        val result = rig.play()

        assertEquals(StreamResolution.Resolved(gammaSong, streamFor(gammaSong), ResolvedVia.Matched(1.0, saved = false)), result)
        assertEquals(2, beta.base.resolveCalls.size) // one network retry
        assertEquals(listOf(gammaSong), rig.matches.matches.map { it.ref })
    }

    @Test
    fun `when every accepted recording fails to play the song is not remembered as unmatched`() = runTest {
        beta.base.defaultResult = { AppResult.Failure(AppError.NotFound) }
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        val failure = (rig.play() as StreamResolution.Unavailable).failure as PlaybackFailure.NoConfidentMatch
        assertEquals(
            listOf(FallbackOutcome.MatchFailed(SourceFailure.Failed(betaSong, AppError.NotFound))),
            failure.outcomes,
        )
        rig.play()
        assertEquals(2, catalog.queries.size)
    }

    @Test
    fun `the higher playback priority provider's recording plays first`() = runTest {
        val gamma = FakeFallbackPlaybackProvider("gamma")
        val gammaSong = ref("gamma", "g1")
        val catalogs = listOf(
            ScriptedCatalog.answering("beta", FallbackSong.same(betaSong)),
            ScriptedCatalog.answering("gamma", FallbackSong.same(gammaSong)),
        )
        val rig = FallbackTestRig(
            listOf(alpha, beta, gamma), catalogs,
            playbackSettings = mapOf(gamma.id to ProviderSetting(enabled = true, priority = 1)),
        )

        assertEquals(gammaSong, (rig.play() as StreamResolution.Resolved).ref)
        assertTrue(beta.base.resolveCalls.isEmpty())
    }

    @Test
    fun `cancelling a search passes the cancellation on and remembers nothing`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong, title = "Hold On (Live)"))
            .apply { searchDelay = 5.seconds }
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        val job = launch { rig.play() }
        advanceTimeBy(1.seconds)
        runCurrent()
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)

        rig.play()
        assertEquals(2, catalog.queries.size) // searched again: the cancelled search was not cached
        assertTrue(rig.matches.matches.isEmpty())
    }

    @Test
    fun `two players opening the same song search once`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong)).apply { searchDelay = 2.seconds }
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        val results = listOf(async { rig.play() }, async { rig.play() }).awaitAll()

        assertEquals(1, catalog.queries.size)
        assertEquals(
            setOf(ResolvedVia.Matched(1.0, saved = false), ResolvedVia.Matched(1.0, saved = true)),
            results.map { (it as StreamResolution.Resolved).via }.toSet(),
        )
    }

    @Test
    fun `a match that can't be stored still plays`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))
        rig.matches.failWith = IllegalStateException("disk full")

        assertEquals(betaSong, (rig.play() as StreamResolution.Resolved).ref)
    }
}
