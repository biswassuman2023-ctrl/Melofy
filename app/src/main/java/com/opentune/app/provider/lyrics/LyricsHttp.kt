package com.opentune.app.provider.lyrics

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.remote.safeApiCall
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Qualifier
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlin.time.toKotlinDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The name, version and web page Melofy gives to lyrics services, as LRCLIB asks every app to. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LyricsUserAgent

/** What lyrics sources ask the network with: the shared client, Melofy's name, and manners. */
class LyricsHttp @Inject constructor(
    val client: HttpClient,
    @param:LyricsUserAgent val userAgent: String,
    private val clock: Clock,
) {
    /** One for each service, so a busy one never holds up another. */
    fun gate() = RequestGate(clock)

    suspend inline fun <reified T> get(gate: RequestGate, url: String, parameters: Map<String, String>): AppResult<T> = gate.pass {
        client.get(url) {
            header(HttpHeaders.UserAgent, userAgent)
            parameters.forEach { (name, value) -> parameter(name, value) }
        }.body<T>()
    }
}

/**
 * One request at a time to a service, a little apart. When it says it is busy, its `Retry-After` is
 * kept to, with some chance added so that phones don't all come back together: a short wait is sat
 * out once, and during a longer one nothing is sent at all.
 */
class RequestGate(private val clock: Clock, private val random: Random = Random.Default) {
    private val mutex = Mutex()
    private var lastEnded: Instant? = null
    private var busyUntil: Instant? = null

    suspend fun <T> pass(request: suspend () -> T): AppResult<T> = mutex.withLock {
        if (busyUntil?.isAfter(clock.instant()) == true) return AppResult.Failure(AppError.Network)
        val first = send(request)
        val wait = first.wait ?: return first.result
        if (wait > LONGEST_SIT_OUT) return first.result
        delay(wait)
        busyUntil = null
        send(request).result
    }

    private class Sent<T>(val result: AppResult<T>, val wait: Duration?)

    private suspend fun <T> send(request: suspend () -> T): Sent<T> {
        lastEnded?.let { ended ->
            val rest = APART - java.time.Duration.between(ended, clock.instant()).toKotlinDuration()
            if (rest.isPositive()) delay(rest)
        }
        var wait: Duration? = null
        val result = try {
            safeApiCall {
                try {
                    request()
                } catch (e: ResponseException) {
                    wait = e.askedWait()
                    throw e
                }
            }
        } finally {
            lastEnded = clock.instant()
        }
        wait?.let { busyUntil = clock.instant() + it.toJavaDuration() }
        return Sent(result, wait)
    }

    private fun ResponseException.askedWait(): Duration? {
        val status = response.status
        if (status != HttpStatusCode.TooManyRequests && status != HttpStatusCode.ServiceUnavailable) return null
        val asked = response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.seconds ?: UNSAID_WAIT
        return asked.coerceIn(Duration.ZERO, LONGEST_WAIT) * (1 + random.nextDouble(CHANCE))
    }

    private companion object {
        val APART = 300.milliseconds
        val LONGEST_SIT_OUT = 3.seconds
        val UNSAID_WAIT = 1.minutes
        val LONGEST_WAIT = 60.minutes
        const val CHANCE = 0.3
    }
}
