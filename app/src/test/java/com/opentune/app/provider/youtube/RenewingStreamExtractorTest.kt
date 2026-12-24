package com.opentune.app.provider.youtube

import com.metrolist.innertubex.extraction.StreamAttemptDiagnostic
import com.metrolist.innertubex.extraction.StreamDiagnostics
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.StreamResolveException.Reason
import com.opentune.app.domain.model.AudioQuality
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** A YouTube session that has gone bad is given up, as a force stop used to do; nothing else is. */
class RenewingStreamExtractorTest {
    private val time = TestTimeSource()
    private val sessions = mutableListOf(Session())
    private var next: () -> Session = { Session() }
    private val extractor = RenewingStreamExtractor(sessions[0], time) { next().also { sessions += it } }

    @Test
    fun `songs that play never open a new session`() = runTest {
        repeat(20) { assertEquals(GOOD, play()) }
        assertEquals(1, sessions.size)
    }

    @Test
    fun `in a session gone bad the refused song plays at once in a new one, and so do the next`() = runTest {
        sessions[0].answer = { throw refused() }
        repeat(3) { assertEquals(GOOD, play()) }
        assertEquals(listOf(1, 3), sessions.map { it.asked })
    }

    @Test
    fun `a stream Melofy can't play counts as refused`() = runTest {
        for (bad in listOf(null, GOOD.copy(isSabr = true))) {
            sessions.last().answer = { bad }
            assertEquals(GOOD, play())
            time += 3.minutes
        }
    }

    @Test
    fun `songs that are really gone are reported and don't open a session each`() = runTest {
        sessions[0].answer = { throw refused() }
        next = { Session { throw refused() } }
        repeat(5) { assertEquals(Reason.NO_PLAYABLE_STREAM, (failure() as StreamResolveException).reason) }
        assertEquals(2, sessions.size)
        time += 2.minutes
        failure()
        assertEquals(3, sessions.size)
    }

    @Test
    fun `when YouTube asks to sign in nothing is worked around`() = runTest {
        sessions[0].answer = { throw refused("playability:LOGIN_REQUIRED") }
        repeat(4) { failure() }
        sessions[0].answer = { throw StreamResolveException(Reason.AGE_RESTRICTED, "m", null, null) }
        repeat(4) { failure() }
        assertEquals(1, sessions.size)
    }

    @Test
    fun `two failures to answer in a row make the next song start afresh`() = runTest {
        sessions[0].answer = { throw StreamResolveException(Reason.NETWORK, "m", null, null) }
        failure()
        failure()
        assertEquals(1, sessions.size)
        assertEquals(GOOD, play())
        assertEquals(2, sessions.size)
    }

    @Test
    fun `one failure between songs that play changes nothing`() = runTest {
        repeat(4) {
            sessions[0].answer = { throw StreamResolveException(Reason.NETWORK, "m", null, null) }
            failure()
            sessions[0].answer = { GOOD }
            play()
        }
        assertEquals(1, sessions.size)
    }

    @Test
    fun `giving up a slow song counts, skipping one quickly doesn't`() = runTest {
        sessions[0].answer = { awaitCancellation() }
        suspend fun leaveAfter(seconds: Int) {
            val song = launch { play() }
            runCurrent()
            time += seconds.seconds
            song.cancelAndJoin()
        }
        repeat(5) { leaveAfter(2) }
        assertEquals(1, sessions.size)
        repeat(2) { leaveAfter(10) }
        assertEquals(GOOD, play())
        assertEquals(2, sessions.size)
    }

    @Test
    fun `songs refused together share one new session`() = runTest {
        sessions[0].answer = { kotlinx.coroutines.delay(100); throw refused() }
        assertTrue(List(4) { async { play() } }.awaitAll().all { it == GOOD })
        assertEquals(2, sessions.size)
    }

    @Test
    fun `warming up warms the session in use`() = runTest {
        sessions[0].answer = { throw refused() }
        play()
        extractor.prewarm()
        assertEquals(listOf(0, 1), sessions.map { it.warmed })
    }

    private suspend fun play() = extractor.extract("BSTsnWoslP4", AudioQuality.HIGH)
    private suspend fun failure() = runCatching { play() }.exceptionOrNull()!!

    private fun refused(outcome: String = "playability:UNPLAYABLE") = StreamResolveException(
        Reason.NO_PLAYABLE_STREAM, "m", null, StreamDiagnostics(listOf(StreamAttemptDiagnostic("VISIONOS", "p", "agent", outcome)), false),
    )

    private class Session(var answer: suspend () -> YouTubeAudioStream? = { GOOD }) : YouTubeStreamExtractor {
        var asked = 0
        var warmed = 0
        override suspend fun extract(videoId: String, quality: AudioQuality) = answer.also { asked++ }()
        override suspend fun prewarm() { warmed++ }
    }

    private companion object {
        val GOOD = audioStream()
    }
}
