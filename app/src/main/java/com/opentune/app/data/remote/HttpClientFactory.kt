package com.opentune.app.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.Json

/** Time limits applied to every request made through the shared client. */
data class NetworkTimeouts(
    val request: Duration = 15.seconds,
    val connect: Duration = 10.seconds,
    val socket: Duration = 15.seconds,
)

/**
 * JSON settings for remote APIs: tolerate fields we don't model and omit nulls when encoding,
 * so a provider adding a field to its response never breaks parsing.
 */
fun networkJson(): Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/**
 * Builds the HTTP client shared by remote providers. The engine is a parameter so tests can pass
 * Ktor's MockEngine; production uses OkHttp (see `NetworkModule`).
 *
 * Non-2xx responses throw (`expectSuccess = true`), and [safeApiCall] turns them into `AppError`s.
 * No base URL or auth is set here: each provider configures its own per request.
 */
fun createHttpClient(
    engine: HttpClientEngine,
    json: Json,
    timeouts: NetworkTimeouts = NetworkTimeouts(),
): HttpClient = HttpClient(engine) {
    expectSuccess = true
    install(ContentNegotiation) {
        json(json)
    }
    install(HttpTimeout) {
        requestTimeoutMillis = timeouts.request.inWholeMilliseconds
        connectTimeoutMillis = timeouts.connect.inWholeMilliseconds
        socketTimeoutMillis = timeouts.socket.inWholeMilliseconds
    }
}
