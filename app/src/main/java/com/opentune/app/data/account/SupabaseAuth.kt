package com.opentune.app.data.account

import com.opentune.app.core.config.AccountConfig
import com.opentune.app.domain.model.GoogleIdentity
import io.ktor.client.HttpClient
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.time.Clock
import javax.inject.Inject
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** What came of asking the server. */
internal sealed interface Reply<out T> {
    class Given<T>(val value: T) : Reply<T>

    /** The server said no. [code] is its own word for why, if it gave one. */
    class Denied(val status: Int, val code: String?) : Reply<Nothing>

    /** [sent]: the request may have arrived, and only the answer was lost. */
    class NoAnswer(val sent: Boolean) : Reply<Nothing>
}

/**
 * The five questions Melofy asks Supabase, over the app's shared HTTP client: Auth's documented
 * REST interface, and Melofy's own `delete-account` function (`supabase/functions`). Nothing asked
 * or answered here is ever logged.
 */
internal class SupabaseAuth @Inject constructor(
    private val http: HttpClient,
    private val json: Json,
    private val config: AccountConfig,
    private val clock: Clock,
) {
    suspend fun signIn(google: GoogleIdentity): Reply<AccountSession> = session("id_token") {
        put("provider", "google")
        put("id_token", google.idToken)
        put("nonce", google.nonce)
    }

    suspend fun refresh(refreshToken: String): Reply<AccountSession> = session("refresh_token") { put("refresh_token", refreshToken) }

    /** Whose token this is: the server looks up the user and the session, not only the signature. */
    suspend fun user(accessToken: String): Reply<SavedUser> =
        ask(HttpMethod.Get, "/auth/v1/user", { signedBy(accessToken) }) { json.decodeFromString<UserAnswer>(it).toSaved() }

    /** Ends this phone's session only. */
    suspend fun signOut(accessToken: String): Reply<Unit> =
        ask(HttpMethod.Post, "/auth/v1/logout?scope=local", { signedBy(accessToken) }) { }

    /** Deletes the account the token belongs to. No id is sent: the server takes it from the token. */
    suspend fun deleteAccount(accessToken: String): Reply<Boolean> =
        ask(HttpMethod.Post, "/functions/v1/delete-account", { signedBy(accessToken) }) { json.decodeFromString<DeletedAnswer>(it).deleted }

    private suspend fun session(grant: String, body: JsonObjectBuilder.() -> Unit): Reply<AccountSession> =
        ask(
            HttpMethod.Post,
            "/auth/v1/token?grant_type=$grant",
            { setBody(TextContent(buildJsonObject(body).toString(), ContentType.Application.Json)) },
        ) { text ->
            val answer = json.decodeFromString<SessionAnswer>(text)
            AccountSession(
                project = config.url,
                accessToken = answer.accessToken,
                refreshToken = answer.refreshToken,
                // By this phone's clock, which is what it is compared with later.
                expiresAt = clock.instant().epochSecond + answer.expiresIn,
                user = answer.user.toSaved(),
            )
        }

    private fun HttpRequestBuilder.signedBy(accessToken: String) = header(HttpHeaders.Authorization, "Bearer $accessToken")

    private suspend fun <T> ask(method: HttpMethod, path: String, addTo: HttpRequestBuilder.() -> Unit, read: (String) -> T): Reply<T> {
        val response: HttpResponse
        val text: String
        try {
            response = http.request(config.url + path) {
                this.method = method
                expectSuccess = false
                header("apikey", config.key)
                addTo(this)
            }
            text = response.bodyAsText()
        } catch (e: IOException) {
            return Reply.NoAnswer(sent = !e.isNoConnection())
        }
        if (!response.status.isSuccess()) return Reply.Denied(response.status.value, errorCode(text))
        return try {
            Reply.Given(read(text))
        } catch (_: SerializationException) {
            Reply.Denied(response.status.value, null)
        }
    }

    /** `error_code` or, from newer servers, `code`; `error` from functions and older ones. */
    private fun errorCode(text: String): String? = try {
        val answer = json.decodeFromString<JsonObject>(text)
        listOf("error_code", "code", "error").firstNotNullOfOrNull { name -> (answer[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull }
    } catch (_: SerializationException) {
        null
    }

    /** The server was never reached. */
    private fun IOException.isNoConnection() =
        this is UnknownHostException || this is ConnectException || this is NoRouteToHostException || this is ConnectTimeoutException

    @Serializable
    private class SessionAnswer(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String,
        @SerialName("expires_in") val expiresIn: Long,
        val user: UserAnswer,
    )

    @Serializable
    private class UserAnswer(
        val id: String,
        val email: String? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("user_metadata") val metadata: JsonObject? = null,
    ) {
        /** Name and picture only as Google gave them; nothing is made up for one that is missing. */
        fun toSaved() = SavedUser(
            id = id,
            name = words("full_name") ?: words("name"),
            email = email?.takeIf { it.isNotBlank() },
            picture = (words("avatar_url") ?: words("picture"))?.takeIf { it.startsWith("https://") },
            createdAt = createdAt,
        )

        private fun words(name: String): String? = (metadata?.get(name) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }

    @Serializable
    private class DeletedAnswer(val deleted: Boolean = false)
}
