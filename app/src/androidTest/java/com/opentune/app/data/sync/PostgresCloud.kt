package com.opentune.app.data.sync

import com.opentune.app.data.account.Reply
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Real Postgres with Melofy's migrations, on the computer the emulator runs on (`adb reverse`). By hand only: `-e melofyPostgres 5599`. */
internal class PostgresCloud(private val port: Int) : CloudLibrary {

    override suspend fun push(token: String, phone: String, turn: Long, changes: List<CloudChange>) = ask(token, "push_library", CloudAnswer.serializer()) {
        put("phone", phone)
        put("turn", turn)
        put("changes", syncJson.encodeToJsonElement(ListSerializer(CloudChange.serializer()), changes))
    }

    override suspend fun pull(token: String, phone: String, after: Long, most: Int) = ask(token, "pull_library", CloudPage.serializer()) {
        put("phone", phone)
        put("after", after)
        put("most", most)
    }

    override suspend fun settings(token: String, phone: String, changes: List<CloudChoice>) = ask(token, "sync_settings", CloudSettings.serializer()) {
        put("phone", phone)
        put("changes", syncJson.encodeToJsonElement(ListSerializer(CloudChoice.serializer()), changes))
    }

    override suspend fun history(token: String, phone: String, known: Long, forget: List<CloudForgotten>, plays: List<CloudPlays>) =
        ask(token, "sync_history", CloudHistory.serializer()) {
            put("phone", phone)
            put("known", known)
            put("forget", syncJson.encodeToJsonElement(ListSerializer(CloudForgotten.serializer()), forget))
            put("plays", syncJson.encodeToJsonElement(ListSerializer(CloudPlays.serializer()), plays))
        }

    private suspend fun <T> ask(user: String, function: String, answer: DeserializationStrategy<T>, body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): Reply<T> =
        withContext(Dispatchers.IO) {
            Socket("127.0.0.1", port).use { socket ->
                val bytes = buildJsonObject(body).toString().toByteArray()
                socket.getOutputStream().apply {
                    write("POST /$user/$function HTTP/1.0\r\nContent-Length: ${bytes.size}\r\n\r\n".toByteArray())
                    write(bytes)
                    flush()
                }
                val text = socket.getInputStream().readBytes().decodeToString()
                val status = text.substringAfter(' ').substringBefore(' ').toInt()
                val json = text.substringAfter("\r\n\r\n")
                if (status == 200) Reply.Given(syncJson.decodeFromString(answer, json))
                else Reply.Denied(status, (syncJson.decodeFromString(JsonObject.serializer(), json)["code"] as? JsonPrimitive)?.contentOrNull)
            }
        }
}
