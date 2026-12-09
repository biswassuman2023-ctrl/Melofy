package com.opentune.app.playback.player

import androidx.media3.common.PlaybackException
import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.FallbackOutcome
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SourceFailure
import com.opentune.app.testing.ref
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** [PlaybackProblems], [ConsecutiveFailures] and [ShuffleOrders]. */
class PlaybackPoliciesTest {

    private val a = ref("p", "a")
    private val b = ref("q", "b")
    private val notFound = SourceFailure.Failed(a, AppError.NotFound)
    private val network = SourceFailure.Failed(a, AppError.Network)
    private val timedOut = SourceFailure.TimedOut(b)

    private fun kind(failure: PlaybackFailure) =
        PlaybackProblems.classify(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, ErrorEvidence.Unavailable(failure))

    @Test
    fun `resolver failures are network problems only when every tried source failed for network reasons`() {
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, kind(PlaybackFailure.NoPlayableSource))
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, kind(PlaybackFailure.AllSourcesFailed(listOf(notFound))))
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, kind(PlaybackFailure.AllSourcesFailed(listOf(network, notFound))))
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, kind(PlaybackFailure.AllSourcesFailed(listOf(SourceFailure.Failed(a, AppError.Unexpected("x"))))))
        assertEquals(PlaybackProblemKind.NETWORK, kind(PlaybackFailure.AllSourcesFailed(listOf(network, timedOut))))
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, kind(PlaybackFailure.AllSourcesFailed(emptyList())))
    }

    @Test
    fun `fallback failures follow the song's own attempts`() {
        val outcomes = listOf(FallbackOutcome.NoCandidates(ProviderId("q")))
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, kind(PlaybackFailure.NoConfidentMatch(listOf(notFound), outcomes)))
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, kind(PlaybackFailure.NoConfidentMatch(emptyList(), outcomes, recentlySearched = true)))
        assertEquals(PlaybackProblemKind.NETWORK, kind(PlaybackFailure.NoConfidentMatch(listOf(timedOut), outcomes)))
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, kind(PlaybackFailure.FallbackTimedOut(listOf(notFound))))
        assertEquals(PlaybackProblemKind.NETWORK, kind(PlaybackFailure.FallbackTimedOut(listOf(network))))
    }

    @Test
    fun `refused URLs and invalid song URIs are song-level, other HTTP statuses are network trouble`() {
        val code = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        listOf(403, 404, 410).forEach {
            assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, PlaybackProblems.classify(code, ErrorEvidence.HttpStatus(it)))
        }
        assertEquals(PlaybackProblemKind.NETWORK, PlaybackProblems.classify(code, ErrorEvidence.HttpStatus(503)))
        assertEquals(PlaybackProblemKind.NETWORK, PlaybackProblems.classify(code, ErrorEvidence.HttpStatus(429)))
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, PlaybackProblems.classify(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, ErrorEvidence.InvalidSongUri))
    }

    @Test
    fun `media3 error codes without other evidence`() {
        fun of(code: Int) = PlaybackProblems.classify(code, ErrorEvidence.None)
        assertEquals(PlaybackProblemKind.NETWORK, of(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals(PlaybackProblemKind.NETWORK, of(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT))
        assertEquals(PlaybackProblemKind.NETWORK, of(PlaybackException.ERROR_CODE_TIMEOUT))
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, of(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, of(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertEquals(PlaybackProblemKind.UNSUPPORTED_FORMAT, of(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertEquals(PlaybackProblemKind.UNSUPPORTED_FORMAT, of(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
        assertEquals(PlaybackProblemKind.UNSUPPORTED_FORMAT, of(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))
        assertEquals(PlaybackProblemKind.UNSUPPORTED_FORMAT, of(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertEquals(PlaybackProblemKind.UNKNOWN, of(PlaybackException.ERROR_CODE_UNSPECIFIED))
        assertEquals(PlaybackProblemKind.UNKNOWN, of(PlaybackException.ERROR_CODE_IO_UNSPECIFIED))
        assertEquals(PlaybackProblemKind.UNKNOWN, of(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
        assertEquals(PlaybackProblemKind.UNKNOWN, of(123_456))
    }

    @Test
    fun `only song-level problems are skipped`() {
        assertTrue(PlaybackProblemKind.SONG_UNAVAILABLE.isSongLevel)
        assertTrue(PlaybackProblemKind.UNSUPPORTED_FORMAT.isSongLevel)
        assertFalse(PlaybackProblemKind.NETWORK.isSongLevel)
        assertFalse(PlaybackProblemKind.UNKNOWN.isSongLevel)
    }

    @Test
    fun `song-level failures are skipped until the third in a row`() {
        val failures = ConsecutiveFailures()
        val song = PlaybackProblemKind.SONG_UNAVAILABLE

        assertEquals(FailureDecision.SkipToNext, failures.onFailure(song, hasNext = true))
        assertEquals(FailureDecision.SkipToNext, failures.onFailure(PlaybackProblemKind.UNSUPPORTED_FORMAT, hasNext = true))
        assertEquals(FailureDecision.Stop(StopReason.TOO_MANY_FAILURES), failures.onFailure(song, hasNext = true))
        assertEquals(0, failures.count) // a manual retry starts afresh
        assertEquals(FailureDecision.SkipToNext, failures.onFailure(song, hasNext = true))
    }

    @Test
    fun `a song reaching ready resets the count`() {
        val failures = ConsecutiveFailures()
        failures.onFailure(PlaybackProblemKind.SONG_UNAVAILABLE, true)
        failures.onFailure(PlaybackProblemKind.SONG_UNAVAILABLE, true)
        failures.onSongReady()

        assertEquals(FailureDecision.SkipToNext, failures.onFailure(PlaybackProblemKind.SONG_UNAVAILABLE, true))
        assertEquals(1, failures.count)
    }

    @Test
    fun `network and unknown problems stop at once without counting`() {
        val failures = ConsecutiveFailures()
        failures.onFailure(PlaybackProblemKind.SONG_UNAVAILABLE, true)

        assertEquals(FailureDecision.Stop(StopReason.NOT_SONG_LEVEL), failures.onFailure(PlaybackProblemKind.NETWORK, true))
        assertEquals(FailureDecision.Stop(StopReason.NOT_SONG_LEVEL), failures.onFailure(PlaybackProblemKind.UNKNOWN, true))
        assertEquals(1, failures.count)
    }

    @Test
    fun `a failed last song stops there`() {
        assertEquals(
            FailureDecision.Stop(StopReason.END_OF_QUEUE),
            ConsecutiveFailures().onFailure(PlaybackProblemKind.SONG_UNAVAILABLE, hasNext = false),
        )
        assertThrows(IllegalArgumentException::class.java) { ConsecutiveFailures(limit = 0) }
    }

    @Test
    fun `shuffle keeps the current song first and shuffles the rest reproducibly`() {
        val order = ShuffleOrders.currentFirst(size = 8, current = 5, random = Random(42))

        assertEquals(5, order.first())
        assertEquals((0 until 8).toSet(), order.toSet())
        assertEquals(8, order.size)
        assertArrayEquals(order, ShuffleOrders.currentFirst(8, 5, Random(42)))
        val others = (1..20).map { ShuffleOrders.currentFirst(8, 5, Random(it)).toList() }.toSet()
        assertTrue("the rest should vary with the seed", others.size > 1)
        assertNotEquals((0 until 8).toList(), ShuffleOrders.currentFirst(8, 0, Random(42)).toList())
    }

    @Test
    fun `small and invalid shuffle inputs`() {
        assertArrayEquals(IntArray(0), ShuffleOrders.currentFirst(0, 0, Random(1)))
        assertArrayEquals(intArrayOf(0), ShuffleOrders.currentFirst(1, 0, Random(1)))
        assertThrows(IllegalArgumentException::class.java) { ShuffleOrders.currentFirst(3, 3, Random(1)) }
    }

    @Test
    fun `moving the current song to the front keeps the others' order`() {
        assertArrayEquals(intArrayOf(3, 2, 0, 4, 1), ShuffleOrders.moveToFront(intArrayOf(2, 0, 3, 4, 1), 3))
        assertArrayEquals(intArrayOf(2, 0, 1), ShuffleOrders.moveToFront(intArrayOf(2, 0, 1), 2))
    }

    @Test
    fun `songs added while shuffled always go after the current song`() {
        // Played so far: 4 then 1 (current). Media3 put the added 5 and 6 among the played songs.
        val media3 = intArrayOf(6, 4, 5, 1, 0, 3, 2)
        repeat(50) { seed ->
            val fixed = ShuffleOrders.afterPlaylistChange(media3, current = 1, added = setOf(5, 6), currentFirst = false, random = Random(seed))
            assertEquals(listOf(4, 1), fixed.take(2))
            assertEquals((0..6).toSet(), fixed.toSet())
            assertEquals(listOf(0, 3, 2), fixed.filter { it in setOf(0, 3, 2) }) // the others keep their order
        }
    }

    @Test
    fun `a playlist change that changed the current song moves it to the front`() {
        val fixed = ShuffleOrders.afterPlaylistChange(intArrayOf(2, 0, 3, 1), current = 3, added = emptySet(), currentFirst = true, random = Random(1))
        assertArrayEquals(intArrayOf(3, 2, 0, 1), fixed)
        // A newly added current song (Play Now) is never moved after itself.
        val playNow = ShuffleOrders.afterPlaylistChange(intArrayOf(0, 2, 1), current = 2, added = setOf(2), currentFirst = true, random = Random(1))
        assertEquals(2, playNow.first())
        assertEquals(setOf(0, 1, 2), playNow.toSet())
    }

    @Test
    fun `a shuffled order is carried across moves and removals by song id`() {
        // Shuffled: c, y, a, e, b. Then a is removed and b moves to the front of the playlist.
        val carried = ShuffleOrders.carryOver(previous = listOf("c", "y", "a", "e", "b"), ids = listOf("b", "c", "y", "e", "x"))
        assertEquals(listOf(1, 2, 3, 0, 4), carried.order.toList()) // c, y, e, b, then the added x
        assertEquals(setOf(4), carried.added)
        // Nothing known yet: everything counts as added, in playlist order.
        val fresh = ShuffleOrders.carryOver(emptyList(), listOf("p", "q"))
        assertEquals(listOf(0, 1), fresh.order.toList())
        assertEquals(setOf(0, 1), fresh.added)
    }

    @Test
    fun `a saved shuffle order is restored by song id`() {
        val order = ShuffleOrders.restoredOrder(saved = listOf("c", "a", "d", "b"), ids = listOf("a", "b", "c", "d"))
        assertEquals(listOf(2, 0, 3, 1), order?.toList())
    }

    @Test
    fun `a saved shuffle order that doesn't hold exactly the playlist's songs is not used`() {
        val ids = listOf("a", "b", "c")
        assertEquals(null, ShuffleOrders.restoredOrder(listOf("a", "b"), ids)) // incomplete
        assertEquals(null, ShuffleOrders.restoredOrder(listOf("a", "b", "x"), ids)) // another song
        assertEquals(null, ShuffleOrders.restoredOrder(listOf("a", "a", "b"), ids)) // duplicate
        assertEquals(null, ShuffleOrders.restoredOrder(listOf("a", "b", "c"), listOf("a", "b", "b"))) // duplicate in the playlist
        assertEquals(null, ShuffleOrders.restoredOrder(emptyList(), ids))
    }

    @Test
    fun `an unchanged order stays as it is`() {
        val order = intArrayOf(3, 0, 2, 1)
        assertArrayEquals(order, ShuffleOrders.afterPlaylistChange(order, 0, emptySet(), currentFirst = false, random = Random(1)))
        assertThrows(IllegalArgumentException::class.java) {
            ShuffleOrders.afterPlaylistChange(order, 7, emptySet(), currentFirst = false, random = Random(1))
        }
    }
}
