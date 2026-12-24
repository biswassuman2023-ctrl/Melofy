package com.opentune.app.data.sync

import com.opentune.app.core.config.AccountConfig
import com.opentune.app.data.account.Reply
import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is sent to the two database functions, and what becomes of each answer. */
class SupabaseLibraryTest {

    private val asked = ArrayList<Triple<String, String?, String>>()

    private fun library(status: Int = 200, text: String) = SupabaseLibrary(
        createHttpClient(
            MockEngine { request ->
                asked += Triple(request.url.toString(), request.headers["Authorization"], (request.body as TextContent).text)
                if (status == 0) throw IOException("gone")
                respond(text, HttpStatusCode.fromValue(status))
            },
            networkJson(),
        ),
        AccountConfig("https://project.test/", "publishable", "web"),
    )

    @Test
    fun `a push names the phone, its number and only what changed`() = runTest {
        val change = CloudChange(FAVOURITE, at = 5, base = 3, seq = 9, on = true, added = 5, song = CloudSong("youtube/abc", "Hold On"))
        val answer = library(text = """{"lost":[{"kind":"playlist","rev":8,"at":4,"id":"p","name":"Late","created":1,"deleted":true}]}""").push("token", "phone", 7, listOf(change))
        assertEquals("https://project.test/rest/v1/rpc/push_library", asked.single().first)
        assertEquals("Bearer token", asked.single().second)
        assertEquals(
            """{"phone":"phone","turn":7,"changes":[{"kind":"favourite","seq":9,"at":5,"base":3,"on":true,"added":5,"song":{"key":"youtube/abc","title":"Hold On"}}]}""",
            asked.single().third,
        )
        assertTrue((answer as Reply.Given).value.lost.single().deleted)
    }

    @Test
    fun `a pull asks for what is newer, and reads a page`() = runTest {
        val page = library(text = """{"head":12,"next":11,"more":true,"rows":[{"kind":"track","rev":11,"at":4,"id":"p","on":true,"added":1,"rank":"i","song":{"key":"youtube/abc","title":"Hold On"},"new":1}]}""")
            .pull("token", "phone", 10, 500)
        assertEquals("""{"phone":"phone","after":10,"most":500}""", asked.single().third)
        page as Reply.Given
        assertEquals(CloudPage(listOf(CloudRow(TRACK, 11, 4, "p", on = true, added = 1, rank = "i", song = CloudSong("youtube/abc", "Hold On"))), 12, 11, true), page.value)
    }

    @Test
    fun `settings and history are asked by their own names, and say only what they must`() = runTest {
        val settings = library(text = """{"settings":[{"name":"theme","value":"DARK","stamp":9}]}""").settings("token", "phone", listOf(CloudChoice("theme", "DARK", 9, 4)))
        assertEquals("https://project.test/rest/v1/rpc/sync_settings", asked.single().first)
        assertEquals("""{"phone":"phone","changes":[{"name":"theme","value":"DARK","at":9,"base":4}]}""", asked.single().third)
        assertEquals(CloudSettings(listOf(CloudSetting("theme", "DARK", 9))), (settings as Reply.Given).value)
        asked.clear()
        val history = library(text = """{"head":3,"behind":true,"forgotten":[{"key":"","at":2}],"rows":[{"song":{"key":"youtube/abc","title":"Hold On"},"plays":2,"last":5}]}""")
            .history("token", "phone", 1, listOf(CloudForgotten("youtube/x", 4)), listOf(CloudPlays(CloudSong("youtube/abc", "Hold On"), 1, 3)))
        assertEquals("https://project.test/rest/v1/rpc/sync_history", asked.single().first)
        assertEquals(
            """{"phone":"phone","known":1,"forget":[{"key":"youtube/x","at":4}],"plays":[{"song":{"key":"youtube/abc","title":"Hold On"},"plays":1,"last":3}]}""",
            asked.single().third,
        )
        assertEquals(CloudHistory(3, true, listOf(CloudForgotten("", 2)), listOf(CloudPlays(CloudSong("youtube/abc", "Hold On"), 2, 5))), (history as Reply.Given).value)
    }

    @Test
    fun `faults are told apart, and an answer nobody can read is the server's fault`() = runTest {
        suspend fun denied(status: Int, text: String) = (library(status, text).pull("t", "p", 0, 1) as Reply.Denied).let { it.status to it.code }
        assertEquals(409 to "23503", denied(409, """{"code":"23503","message":"no such playlist"}"""))
        assertEquals(500 to null, denied(500, "<html>"))
        assertEquals(502 to null, denied(200, "<html>"))
        assertTrue(library(0, "").pull("t", "p", 0, 1) is Reply.NoAnswer)
    }
}
