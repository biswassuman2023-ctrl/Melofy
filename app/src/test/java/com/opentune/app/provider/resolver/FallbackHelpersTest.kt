package com.opentune.app.provider.resolver

import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SongMatch
import com.opentune.app.testing.MutableClock
import com.opentune.app.testing.ref
import java.time.Instant
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** [NoMatchCache], [SongLocks], [FallbackConfig] and [SongMatch] rules. */
class FallbackHelpersTest {

    private val song = SongId("s1")

    @Test
    fun `the no-match cache forgets a song after its lifetime`() {
        val clock = MutableClock()
        val cache = NoMatchCache(clock, 30.minutes, 10)
        cache.put(song)

        clock.advance(30.minutes - 1.seconds)
        assertTrue(cache.contains(song))
        clock.advance(1.seconds)
        assertFalse(cache.contains(song))
    }

    @Test
    fun `the no-match cache drops its oldest song when full`() {
        val cache = NoMatchCache(MutableClock(), 30.minutes, 2)
        cache.put(SongId("a"))
        cache.put(SongId("b"))
        cache.put(SongId("c"))

        assertFalse(cache.contains(SongId("a")))
        assertTrue(cache.contains(SongId("b")))
        assertTrue(cache.contains(SongId("c")))
    }

    @Test
    fun `song locks serialise one song, not others, and clean up after themselves`() = runTest {
        val locks = SongLocks()
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()

        launch { locks.withLock(song) { order += "first"; release.await() } }
        launch { locks.withLock(song) { order += "second" } }
        launch { locks.withLock(SongId("other")) { order += "other" } }
        runCurrent()

        assertEquals(listOf("first", "other"), order)
        assertEquals(1, locks.activeCount())
        release.complete(Unit)
        runCurrent()
        assertEquals(listOf("first", "other", "second"), order)
        assertEquals(0, locks.activeCount())
    }

    @Test
    fun `a cancelled waiter releases its lock entry`() = runTest {
        val locks = SongLocks()
        val release = CompletableDeferred<Unit>()
        launch { locks.withLock(song) { release.await() } }
        val waiter = launch { locks.withLock(song) { } }
        runCurrent()

        waiter.cancel()
        release.complete(Unit)
        runCurrent()

        assertEquals(0, locks.activeCount())
    }

    @Test
    fun `fallback config refuses impossible values`() {
        assertThrows(IllegalArgumentException::class.java) { FallbackConfig(totalBudget = 5.seconds, searchBudget = 8.seconds) }
        assertThrows(IllegalArgumentException::class.java) { FallbackConfig(candidateLimit = 0) }
        assertThrows(IllegalArgumentException::class.java) { FallbackConfig(noMatchTtl = 0.seconds) }
        assertEquals(20.seconds, FallbackConfig().totalBudget)
        assertEquals(8.seconds, FallbackConfig().searchBudget)
        assertEquals(30.minutes, FallbackConfig().noMatchTtl)
    }

    @Test
    fun `a song match needs a confidence above 0 and at most 1 and a matcher version`() {
        val at = Instant.EPOCH
        assertThrows(IllegalArgumentException::class.java) { SongMatch(song, ref("b", "1"), 0.0, 1, at) }
        assertThrows(IllegalArgumentException::class.java) { SongMatch(song, ref("b", "1"), 1.01, 1, at) }
        assertThrows(IllegalArgumentException::class.java) { SongMatch(song, ref("b", "1"), 0.9, 0, at) }
        SongMatch(song, ref("b", "1"), 1.0, 1, at)
    }
}
