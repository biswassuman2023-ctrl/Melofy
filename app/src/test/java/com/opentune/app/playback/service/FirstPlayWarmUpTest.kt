package com.opentune.app.playback.service

import androidx.media3.common.Player
import com.opentune.app.domain.model.ProviderId
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirstPlayWarmUpTest {

    private val youtube = ProviderId("youtube")

    private class Script(var answer: suspend (Int) -> Set<ProviderId>) {
        var calls = 0
        suspend fun warmUp(): Set<ProviderId> = answer(++calls)
    }

    /** On the test scheduler, so advanceUntilIdle runs the warm-up (it skips backgroundScope). */
    private val scopes = mutableListOf<CoroutineScope>()

    private fun TestScope.warmUpScope() = CoroutineScope(StandardTestDispatcher(testScheduler)).also { scopes += it }

    private fun FirstPlayWarmUp.cancelScope() = scopes.forEach { it.cancel() }

    private fun TestScope.gate(script: Script, results: MutableList<Set<ProviderId>> = mutableListOf()) =
        FirstPlayWarmUp(scope = warmUpScope(), onResult = { results += it }, warmUp = script::warmUp)

    @Test
    fun `nothing warms up until play is requested`() = runTest {
        val script = Script { setOf(youtube) }
        gate(script)
        advanceUntilIdle()
        assertEquals(0, script.calls)
    }

    @Test
    fun `first play starts one warm-up and later plays start none`() = runTest {
        val script = Script { setOf(youtube) }
        val results = mutableListOf<Set<ProviderId>>()
        val gate = gate(script, results)

        gate.onPlayRequested()
        advanceUntilIdle()
        repeat(5) { gate.onPlayRequested() }
        advanceUntilIdle()

        assertEquals(1, script.calls)
        assertEquals(listOf(setOf(youtube)), results)
    }

    @Test
    fun `plays arriving while the warm-up runs start no second one`() = runTest {
        val release = CompletableDeferred<Unit>()
        val script = Script { release.await(); setOf(youtube) }
        val gate = gate(script)

        gate.onPlayRequested()
        advanceUntilIdle()
        repeat(10) { gate.onPlayRequested() }
        release.complete(Unit)
        advanceUntilIdle()
        gate.onPlayRequested()
        advanceUntilIdle()

        assertEquals(1, script.calls)
    }

    @Test
    fun `play requests from many threads start exactly one warm-up`() = runTest {
        val release = CompletableDeferred<Unit>()
        val script = Script { release.await(); setOf(youtube) }
        val gate = gate(script)

        val threads = List(8) { Thread { repeat(100) { gate.onPlayRequested() } } }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        release.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, gate.attemptCount)
        assertEquals(1, script.calls)
    }

    @Test
    fun `a failed warm-up is retried on the next play`() = runTest {
        val script = Script { call -> if (call == 1) emptySet() else setOf(youtube) }
        val gate = gate(script)

        gate.onPlayRequested()
        advanceUntilIdle()
        gate.onPlayRequested()
        advanceUntilIdle()
        gate.onPlayRequested()
        advanceUntilIdle()

        assertEquals("one failure, one success, then nothing", 2, script.calls)
    }

    @Test
    fun `a throwing warm-up counts as a failure and is retried`() = runTest {
        val script = Script { call -> if (call == 1) throw IOException("offline") else setOf(youtube) }
        val results = mutableListOf<Set<ProviderId>>()
        val gate = gate(script, results)

        gate.onPlayRequested()
        advanceUntilIdle()
        gate.onPlayRequested()
        advanceUntilIdle()

        assertEquals(listOf(emptySet(), setOf(youtube)), results)
    }

    @Test
    fun `warm-ups stop after the maximum number of failed attempts`() = runTest {
        val script = Script { emptySet() }
        val gate = gate(script)

        repeat(10) {
            gate.onPlayRequested()
            advanceUntilIdle()
        }

        assertEquals(FirstPlayWarmUp.MAX_ATTEMPTS, script.calls)
    }

    @Test
    fun `only a user's play request triggers it`() = runTest {
        val script = Script { setOf(youtube) }
        val gate = gate(script)

        gate.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        gate.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        gate.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        advanceUntilIdle()
        assertEquals(0, script.calls)

        gate.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        advanceUntilIdle()
        assertEquals(1, script.calls)
    }

    @Test
    fun `play requests never wait for the warm-up`() = runTest {
        val never = CompletableDeferred<Set<ProviderId>>()
        val script = Script { never.await() }
        val gate = gate(script)

        gate.onPlayRequested() // returns although the warm-up never finishes
        advanceUntilIdle()

        assertEquals(1, script.calls)
        assertTrue(!never.isCompleted)
        gate.cancelScope()
    }
}
