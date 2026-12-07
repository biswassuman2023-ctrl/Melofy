package com.opentune.app.core.common.result

import kotlin.coroutines.cancellation.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppResultTest {

    @Test
    fun `map transforms success value`() {
        val result = AppResult.Success(2).map { it * 10 }
        assertEquals(AppResult.Success(20), result)
    }

    @Test
    fun `map leaves failure untouched`() {
        val failure: AppResult<Int> = AppResult.Failure(AppError.NotFound)
        assertEquals(failure, failure.map { it * 10 })
    }

    @Test
    fun `getOrNull returns null for failure`() {
        assertNull(AppResult.Failure(AppError.Network).getOrNull())
        assertEquals("ok", AppResult.Success("ok").getOrNull())
    }

    @Test
    fun `onSuccess and onFailure run only for the matching case`() {
        var successCalls = 0
        var failureCalls = 0
        AppResult.Success(1).onSuccess { successCalls++ }.onFailure { failureCalls++ }
        AppResult.Failure(AppError.Network).onSuccess { successCalls++ }.onFailure { failureCalls++ }
        assertEquals(1, successCalls)
        assertEquals(1, failureCalls)
    }

    @Test
    fun `appResultOf wraps thrown exception as unexpected error`() {
        val result = appResultOf<Int> { throw IllegalStateException("boom") }
        assertEquals(AppResult.Failure(AppError.Unexpected("boom")), result)
    }

    @Test
    fun `appResultOf rethrows cancellation`() {
        val thrown = runCatching { appResultOf<Int> { throw CancellationException("cancelled") } }
        assertTrue(thrown.exceptionOrNull() is CancellationException)
    }
}
