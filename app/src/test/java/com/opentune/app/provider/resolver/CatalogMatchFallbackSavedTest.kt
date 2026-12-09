package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.model.SongMatch
import com.opentune.app.domain.model.SourceFailure
import com.opentune.app.provider.api.FallbackPlaybackCapability
import com.opentune.app.provider.resolver.matching.TrackMatcher
import com.opentune.app.provider.youtube.YouTubePlaybackProvider
import com.opentune.app.testing.FakeFallbackPlaybackProvider
import com.opentune.app.testing.FakePlaybackProvider
import com.opentune.app.testing.ref
import com.opentune.app.testing.streamFor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Saved matches, the refresh path and fallback eligibility (D2, D5). */
class CatalogMatchFallbackSavedTest {

    private val alpha = FallbackSong.alpha()
    private val beta = FakeFallbackPlaybackProvider("beta")
    private val betaSong = ref("beta", "b1")
    private val ownFailure = SourceFailure.Failed(FallbackSong.ownRef, AppError.NotFound)
    private val ownOnly = StreamResolution.Unavailable(PlaybackFailure.AllSourcesFailed(listOf(ownFailure)))

    private fun FallbackTestRig.saveMatch(ref: com.opentune.app.domain.model.ProviderRef, confidence: Double = 0.9) =
        matches.matches.add(SongMatch(FallbackSong.id, ref, confidence, TrackMatcher.VERSION, clock.now))

    @Test
    fun `a saved match plays without searching`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))
        rig.saveMatch(betaSong, 0.92)

        assertEquals(StreamResolution.Resolved(betaSong, streamFor(betaSong), ResolvedVia.Matched(0.92, saved = true)), rig.play())
        assertTrue(catalog.queries.isEmpty())
    }

    @Test
    fun `saved matches follow playback priority, then confidence`() = runTest {
        val gamma = FakeFallbackPlaybackProvider("gamma")
        val rig = FallbackTestRig(
            listOf(alpha, beta, gamma), emptyList(),
            playbackSettings = mapOf(gamma.id to ProviderSetting(enabled = true, priority = 1)),
        )
        rig.saveMatch(betaSong, 0.99)
        rig.saveMatch(ref("gamma", "g1"), 0.86)

        assertEquals(ref("gamma", "g1"), (rig.play() as StreamResolution.Resolved).ref)
    }

    @Test
    fun `a saved match its provider no longer has is removed and the song is searched again`() = runTest {
        beta.base.enqueue(AppResult.Failure(AppError.NotFound))
        val fresh = ref("beta", "b2")
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(fresh))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))
        rig.saveMatch(betaSong)

        val result = rig.play()

        assertEquals(fresh, (result as StreamResolution.Resolved).ref)
        assertEquals(listOf(fresh), rig.matches.matches.map { it.ref })
    }

    @Test
    fun `a saved match that fails for another reason is kept`() = runTest {
        beta.base.defaultResult = { AppResult.Failure(AppError.Unexpected("HTTP 500")) }
        val rig = FallbackTestRig(listOf(alpha, beta), emptyList())
        rig.saveMatch(betaSong)

        val failure = (rig.play() as StreamResolution.Unavailable).failure as PlaybackFailure.AllSourcesFailed

        assertEquals(listOf(ownFailure, SourceFailure.Failed(betaSong, AppError.Unexpected("HTTP 500"))), failure.attempts)
        assertEquals(listOf(betaSong), rig.matches.matches.map { it.ref })
    }

    @Test
    fun `matches saved by an older matcher version are ignored`() = runTest {
        val rig = FallbackTestRig(listOf(alpha, beta), emptyList())
        rig.matches.matches.add(SongMatch(FallbackSong.id, betaSong, 0.9, TrackMatcher.VERSION + 1, rig.clock.now))

        assertEquals(ownOnly, rig.play())
        assertTrue(beta.base.resolveCalls.isEmpty())
    }

    @Test
    fun `the refresh uses a saved match but never searches`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        assertEquals(ownOnly, rig.refresh())
        assertTrue(catalog.queries.isEmpty())

        rig.saveMatch(betaSong)
        assertEquals(betaSong, (rig.refresh() as StreamResolution.Resolved).ref)
        assertTrue(catalog.queries.isEmpty())
    }

    @Test
    fun `a song without match metadata is never searched and keeps its original failure`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalog))

        assertEquals(ownOnly, rig.play(FallbackSong.request.copy(match = null)))
        assertTrue(catalog.queries.isEmpty())
    }

    @Test
    fun `a song with no own playable source reports that when nothing else is eligible`() = runTest {
        val rig = FallbackTestRig(listOf(beta), emptyList())

        assertEquals(StreamResolution.Unavailable(PlaybackFailure.NoPlayableSource), rig.play())
    }

    @Test
    fun `a provider that did not opt in to fallback is never searched or played`() = runTest {
        val plain = FakePlaybackProvider("beta")
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong))
        val rig = FallbackTestRig(listOf(alpha, plain), listOf(catalog))
        rig.saveMatch(betaSong)

        assertEquals(ownOnly, rig.play())
        assertTrue(catalog.queries.isEmpty())
        assertTrue(plain.resolveCalls.isEmpty())
    }

    @Test
    fun `a provider disabled for playback is never searched or played`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong))
        val rig = FallbackTestRig(
            listOf(alpha, beta), listOf(catalog),
            playbackSettings = mapOf(beta.id to ProviderSetting(enabled = false, priority = 100)),
        )
        rig.saveMatch(betaSong)

        assertEquals(ownOnly, rig.play())
        assertTrue(catalog.queries.isEmpty())
        assertTrue(beta.base.resolveCalls.isEmpty())
    }

    @Test
    fun `a provider whose catalogue is disabled is not searched`() = runTest {
        val catalog = ScriptedCatalog.answering("beta", FallbackSong.same(betaSong))
        val rig = FallbackTestRig(
            listOf(alpha, beta), listOf(catalog),
            catalogSettings = mapOf(beta.id to ProviderSetting(enabled = false, priority = 100)),
        )

        assertEquals(ownOnly, rig.play())
        assertTrue(catalog.queries.isEmpty())
    }

    @Test
    fun `a catalogue without a playback provider of the same id, or the reverse, is not searched`() = runTest {
        val catalogOnly = ScriptedCatalog.answering("gamma", FallbackSong.same(ref("gamma", "g1")))
        val rig = FallbackTestRig(listOf(alpha, beta), listOf(catalogOnly))

        assertEquals(ownOnly, rig.play())
        assertTrue(catalogOnly.queries.isEmpty())
        assertTrue(beta.base.resolveCalls.isEmpty())
    }

    @Test
    fun `a storage error does not stop the song's own failure being reported`() = runTest {
        val rig = FallbackTestRig(listOf(alpha, beta), emptyList())
        rig.matches.failWith = IllegalStateException("disk")

        assertEquals(ownOnly, rig.play(FallbackSong.request.copy(match = null)))
    }

    @Test
    fun `YouTube is not a fallback provider (D2)`() {
        assertFalse(FallbackPlaybackCapability::class.java.isAssignableFrom(YouTubePlaybackProvider::class.java))
    }
}
