package com.opentune.app.playback.controller

import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.SettableFuture
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FutureAwaitTest {

    @Test
    fun `a completed future returns its value at once`() = runTest {
        assertEquals("done", Futures.immediateFuture("done").await())
    }

    @Test
    fun `a pending future resumes the caller when it completes`() = runTest {
        val future = SettableFuture.create<Int>()
        val waiting = async { future.await() }
        runCurrent()
        assertTrue(waiting.isActive)

        future.set(7)

        assertEquals(7, waiting.await())
    }

    @Test
    fun `a failed future throws its cause`() = runTest {
        val future = SettableFuture.create<Int>()
        val waiting = async { runCatching { future.await() } }
        runCurrent()
        future.setException(IOException("no service"))

        val error = waiting.await().exceptionOrNull()
        assertTrue("got $error", error is IOException && error.message == "no service")
        try {
            Futures.immediateFailedFuture<Int>(IllegalStateException("x")).await()
            fail("should throw")
        } catch (e: IllegalStateException) {
            assertEquals("x", e.message)
        }
    }

    @Test
    fun `cancelling the caller cancels the future`() = runTest {
        val future = SettableFuture.create<Int>()
        val waiting = async { future.await() }
        runCurrent()

        waiting.cancel()
        runCurrent()

        assertTrue(future.isCancelled)
    }

    @Test
    fun `a cancelled future cancels the caller`() = runTest {
        val future = SettableFuture.create<Int>()
        val waiting = async { runCatching { future.await() } }
        runCurrent()
        future.cancel(false)

        assertTrue(waiting.await().exceptionOrNull() is CancellationException)
    }
}
