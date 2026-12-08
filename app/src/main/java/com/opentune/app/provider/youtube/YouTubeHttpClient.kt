package com.opentune.app.provider.youtube

import com.opentune.app.data.remote.NetworkTimeouts
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * JSON settings for YouTube. InnerTubeX sends `@Serializable` request bodies whose defaults (the
 * client context) must be written, hence [Json.encodeDefaults]. Responses are read leniently.
 */
internal fun youTubeJson(): Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/**
 * The HTTP client InnerTubeX runs on. It is separate from the shared client (`createHttpClient`):
 * InnerTubeX needs its own JSON settings and checks HTTP statuses itself, so `expectSuccess` stays
 * off. The engine is a parameter so tests can pass Ktor's MockEngine.
 */
internal fun createYouTubeHttpClient(
    engine: HttpClientEngine,
    timeouts: NetworkTimeouts = NetworkTimeouts(),
): HttpClient = HttpClient(engine) {
    install(ContentNegotiation) {
        json(youTubeJson())
    }
    install(HttpTimeout) {
        requestTimeoutMillis = timeouts.request.inWholeMilliseconds
        connectTimeoutMillis = timeouts.connect.inWholeMilliseconds
        socketTimeoutMillis = timeouts.socket.inWholeMilliseconds
    }
}
