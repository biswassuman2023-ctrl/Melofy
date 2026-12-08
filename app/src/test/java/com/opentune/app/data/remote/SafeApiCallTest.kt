package com.opentune.app.data.remote

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SafeApiCallTest {

    @Serializable
    private data class TrackDto(val id: String, val title: String)

    @Test
    fun `decodes JSON body and ignores unknown fields`() = runTest {
        val client = clientRespondingJson("""{"id":"1","title":"Song","extra":{"nested":true}}""")

        val result = safeApiCall { client.get(URL).body<TrackDto>() }

        assertEquals(AppResult.Success(TrackDto(id = "1", title = "Song")), result)
    }

    @Test
    fun `not found and gone map to NotFound`() = runTest {
        for (status in listOf(HttpStatusCode.NotFound, HttpStatusCode.Gone)) {
            assertEquals(status.toString(), AppError.NotFound, errorFor(status))
        }
    }

    @Test
    fun `server errors, rate limiting and request timeout map to Network`() = runTest {
        val statuses = listOf(
            HttpStatusCode.InternalServerError,
            HttpStatusCode.ServiceUnavailable,
            HttpStatusCode.TooManyRequests,
            HttpStatusCode.RequestTimeout,
        )
        for (status in statuses) {
            assertEquals(status.toString(), AppError.Network, errorFor(status))
        }
    }

    @Test
    fun `other client errors map to Unexpected with the status code`() = runTest {
        assertEquals(AppError.Unexpected("HTTP 401"), errorFor(HttpStatusCode.Unauthorized))
        assertEquals(AppError.Unexpected("HTTP 400"), errorFor(HttpStatusCode.BadRequest))
    }

    @Test
    fun `transport failure maps to Network`() = runTest {
        val client = client { throw IOException("connection reset") }

        assertEquals(failure(AppError.Network), safeApiCall { client.get(URL).body<TrackDto>() })
    }

    @Test
    fun `request timeout maps to Network`() = runTest {
        val timeouts = NetworkTimeouts(request = 50.milliseconds)
        val client = client(timeouts) {
            delay(5.seconds)
            respondJson("{}")
        }

        assertEquals(failure(AppError.Network), safeApiCall { client.get(URL).body<TrackDto>() })
    }

    @Test
    fun `malformed JSON maps to Unexpected`() = runTest {
        val client = clientRespondingJson("""{"id":"1",""")

        val result = safeApiCall { client.get(URL).body<TrackDto>() }

        assertTrue(result.toString(), (result as AppResult.Failure).error is AppError.Unexpected)
    }

    @Test
    fun `missing required field maps to Unexpected`() = runTest {
        val client = clientRespondingJson("""{"id":"1"}""")

        val result = safeApiCall { client.get(URL).body<TrackDto>() }

        assertTrue(result.toString(), (result as AppResult.Failure).error is AppError.Unexpected)
    }

    @Test
    fun `cancellation is rethrown instead of becoming a failure`() = runTest {
        try {
            safeApiCall<Unit> { throw CancellationException("cancelled") }
            fail("Expected CancellationException")
        } catch (expected: CancellationException) {
            assertEquals("cancelled", expected.message)
        }
    }

    @Test
    fun `cancelling the caller cancels the request in flight`() = runTest {
        val requestStarted = CompletableDeferred<Unit>()
        val client = client {
            requestStarted.complete(Unit)
            awaitCancellation()
        }
        val call = async(start = CoroutineStart.UNDISPATCHED) {
            safeApiCall { client.get(URL).body<TrackDto>() }
        }

        requestStarted.await()
        call.cancel()

        try {
            call.await()
            fail("Expected the call to be cancelled, not to return a result")
        } catch (expected: CancellationException) {
            assertTrue(call.isCancelled)
        }
    }

    private suspend fun errorFor(status: HttpStatusCode): AppError {
        val client = client { respond(content = "", status = status) }
        val result = safeApiCall { client.get(URL).body<TrackDto>() }
        return (result as AppResult.Failure).error
    }

    private fun clientRespondingJson(body: String): HttpClient = client { respondJson(body) }

    private fun client(
        timeouts: NetworkTimeouts = NetworkTimeouts(),
        handler: MockRequestHandler,
    ): HttpClient = createHttpClient(MockEngine(handler), networkJson(), timeouts)

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )

    private fun failure(error: AppError): AppResult<TrackDto> = AppResult.Failure(error)

    private companion object {
        const val URL = "https://example.test/track"
    }
}
