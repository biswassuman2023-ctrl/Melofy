package com.opentune.app.data.sync

import com.opentune.app.core.config.AccountConfig
import com.opentune.app.data.account.Reply
import io.ktor.client.HttpClient
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import java.io.IOException
import javax.inject.Inject
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** The questions about what is kept in the cloud. Whose it is, the cloud takes from the token alone. */
internal interface CloudLibrary {
    /** Sends changes, all or none. Sending the same ones again is harmless; [turn] rises each time. */
    suspend fun push(token: String, phone: String, turn: Long, changes: List<CloudChange>): Reply<CloudAnswer>

    /** What is newer than [after], except what [phone] wrote itself. */
    suspend fun pull(token: String, phone: String, after: Long, most: Int): Reply<CloudPage>

    /** Sends the settings changed here and gives back all of them. */
    suspend fun settings(token: String, phone: String, changes: List<CloudChoice>): Reply<CloudSettings>

    /** Sends what was taken out and what was played here, and gives back what is newer than [known]. */
    suspend fun history(token: String, phone: String, known: Long, forget: List<CloudForgotten>, plays: List<CloudPlays>): Reply<CloudHistory>
}

/** Melofy's database functions (`supabase/migrations`). Nothing is logged. */
internal class SupabaseLibrary @Inject constructor(private val http: HttpClient, private val config: AccountConfig) : CloudLibrary {

    override suspend fun push(token: String, phone: String, turn: Long, changes: List<CloudChange>): Reply<CloudAnswer> {
        val body = buildJsonObject {
            put("phone", phone)
            put("turn", turn)
            put("changes", syncJson.encodeToJsonElement(ListSerializer(CloudChange.serializer()), changes))
        }
        return ask("push_library", token, body, CloudAnswer.serializer())
    }

    override suspend fun pull(token: String, phone: String, after: Long, most: Int): Reply<CloudPage> {
        val body = buildJsonObject {
            put("phone", phone)
            put("after", after)
            put("most", most)
        }
        return ask("pull_library", token, body, CloudPage.serializer())
    }

    override suspend fun settings(token: String, phone: String, changes: List<CloudChoice>): Reply<CloudSettings> {
        val body = buildJsonObject {
            put("phone", phone)
            put("changes", syncJson.encodeToJsonElement(ListSerializer(CloudChoice.serializer()), changes))
        }
        return ask("sync_settings", token, body, CloudSettings.serializer())
    }

    override suspend fun history(token: String, phone: String, known: Long, forget: List<CloudForgotten>, plays: List<CloudPlays>): Reply<CloudHistory> {
        val body = buildJsonObject {
            put("phone", phone)
            put("known", known)
            put("forget", syncJson.encodeToJsonElement(ListSerializer(CloudForgotten.serializer()), forget))
            put("plays", syncJson.encodeToJsonElement(ListSerializer(CloudPlays.serializer()), plays))
        }
        return ask("sync_history", token, body, CloudHistory.serializer())
    }

    private suspend fun <T> ask(function: String, token: String, body: JsonObject, answer: DeserializationStrategy<T>): Reply<T> {
        val (status, text) = try {
            val response = http.post("${config.url}/rest/v1/rpc/$function") {
                expectSuccess = false
                timeout {
                    requestTimeoutMillis = PATIENCE
                    socketTimeoutMillis = PATIENCE
                }
                header("apikey", config.key)
                header(HttpHeaders.Authorization, "Bearer $token")
                setBody(TextContent(body.toString(), ContentType.Application.Json))
            }
            response.status to response.bodyAsText()
        } catch (_: IOException) {
            return Reply.NoAnswer(sent = true)
        }
        return try {
            if (status.isSuccess()) Reply.Given(syncJson.decodeFromString(answer, text)) else Reply.Denied(status.value, code(text))
        } catch (_: SerializationException) {
            Reply.Denied(BAD_ANSWER, null)
        }
    }

    private fun code(text: String): String? = try {
        (syncJson.decodeFromString(JsonObject.serializer(), text)["code"] as? JsonPrimitive)?.contentOrNull
    } catch (_: SerializationException) {
        null
    }

    private companion object {
        /** A page or batch may take its time on a slow connection. */
        const val PATIENCE = 45_000L

        /** Counted as the server's fault, to be tried again later. */
        const val BAD_ANSWER = 502
    }
}
