package com.opentune.app.data.account

import com.opentune.app.core.config.AccountConfig
import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import com.opentune.app.domain.model.AccountProblem
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.GoogleIdentity
import com.opentune.app.provider.opensubsonic.FlippingBox
import com.opentune.app.testing.MutableClock
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.UnknownHostException
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The account against a small stand-in for Supabase that keeps users and sessions the way it does. */
@OptIn(ExperimentalCoroutinesApi::class)
class SupabaseAccountRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val box = FlippingBox()
    private val file by lazy { File(folder.root, "inside/account") }
    private val clock = MutableClock()
    private val server = Server()
    private val forgotten = ArrayList<String>()
    private var project = "https://project.test"

    private fun TestScope.accounts(config: AccountConfig = AccountConfig("$project/", "publishable", "web-client")): SupabaseAccountRepository {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val http = createHttpClient(MockEngine.create { this.dispatcher = dispatcher; addHandler { server.answer(this, it) } }, networkJson())
        return SupabaseAccountRepository(config, SupabaseAuth(http, networkJson(), config, clock), AccountSessions(file, box, dispatcher), clock, { forgotten += it }, CoroutineScope(dispatcher))
    }

    private fun google(user: String) = GoogleIdentity("google:$user", "nonce")
    private val SupabaseAccountRepository.id get() = (state.value as? AccountState.SignedIn)?.account?.id
    private val SupabaseAccountRepository.confirmed get() = (state.value as AccountState.SignedIn).confirmed

    @Test
    fun `the first sign-in makes an account, and the next one finds the same`() = runTest {
        val accounts = accounts()
        assertEquals(AccountState.SignedOut(), accounts.state.value)
        assertNull(accounts.signIn(google("sam")))
        val sam = (accounts.state.value as AccountState.SignedIn).account
        assertEquals(listOf("id-sam", "Sam", "sam@melofy.test", "https://pictures.test/sam"), listOf(sam.id, sam.name, sam.email, sam.pictureUrl))
        assertEquals("2026-12-24T10:00:00.123456Z", sam.since.toString())
        assertEquals("""{"provider":"google","id_token":"google:sam","nonce":"nonce"}""", server.bodies.first())
        accounts.signOut()
        accounts.signIn(google("sam"))
        assertEquals("id-sam", accounts.id)
        assertEquals(1, server.users.size)
    }

    @Test
    fun `nothing is made up for a user Google says little about`() = runTest {
        val accounts = accounts()
        accounts.signIn(google("quiet"))
        val account = (accounts.state.value as AccountState.SignedIn).account
        assertEquals(listOf<String?>(null, null, null), listOf(account.name, account.email, account.pictureUrl))
    }

    @Test
    fun `the sign-in survives a restart, isn't readable on disk, and is confirmed only by the server`() = runTest {
        accounts().signIn(google("sam"))
        val onDisk = file.readText(Charsets.ISO_8859_1)
        listOf("access", "refresh", "sam").forEach { assertFalse(it, it in onDisk) }

        val again = accounts()
        assertEquals("id-sam", again.id)
        assertFalse(again.confirmed)
        server.offline = UnknownHostException()
        assertEquals(AccountProblem.OFFLINE, again.check())
        assertEquals("still signed in without a connection", "id-sam", again.id)
        assertFalse(again.confirmed)
        server.offline = null
        assertNull(again.check())
        assertTrue(again.confirmed)
        val asked = server.asked.size
        again.check()
        assertEquals("not asked again so soon", asked, server.asked.size)
    }

    @Test
    fun `an old token is renewed, and the new one is kept`() = runTest {
        accounts().signIn(google("sam"))
        clock.advance(2.hours)
        val later = accounts()
        assertNull(later.check())
        assertEquals(listOf("/auth/v1/token", "/auth/v1/user"), server.asked.takeLast(2))
        clock.advance(2.hours)
        assertNull("the refresh token that came with it works", accounts().check())
    }

    @Test
    fun `a token the server refuses early is renewed once`() = runTest {
        val accounts = accounts()
        accounts.signIn(google("sam"))
        server.sessions.values.forEach { it.access = "changed" }
        clock.advance(10.minutes)
        assertNull(accounts.check())
        assertEquals("id-sam", accounts.id)
    }

    @Test
    fun `a session that is over ends here too, and says so`() = runTest {
        for (gone in listOf<(Server) -> Unit>({ it.sessions.clear() }, { it.users.clear() })) {
            for (wait in listOf(10.minutes, 2.hours)) {
                val accounts = accounts()
                accounts.signIn(google("sam"))
                gone(server)
                clock.advance(wait)
                assertEquals(AccountProblem.ENDED, accounts.check())
                assertEquals(AccountState.SignedOut(ended = true), accounts.state.value)
                assertFalse("nothing is left on disk", file.exists())
            }
        }
    }

    @Test
    fun `a fault on the server or a wrong key never signs anyone out`() = runTest {
        for (fault in listOf(500 to "{}", 503 to "<html>", 401 to """{"message":"Invalid API key"}""", 429 to "{}", 200 to "<html>")) {
            for (wait in listOf(10.minutes, 2.hours)) {
                val accounts = accounts()
                accounts.signIn(google("sam"))
                clock.advance(wait)
                server.fault = fault
                assertEquals("$fault", AccountProblem.SERVICE, accounts.check())
                assertEquals("$fault", "id-sam", accounts.id)
                server.fault = null
            }
        }
    }

    @Test
    fun `a sign-in that fails changes nothing`() = runTest {
        val accounts = accounts()
        assertEquals(AccountProblem.REFUSED, accounts.signIn(GoogleIdentity("forged", "nonce")))
        server.fault = 429 to "{}"
        assertEquals(AccountProblem.BUSY, accounts.signIn(google("sam")))
        server.fault = 500 to "{}"
        assertEquals(AccountProblem.SERVICE, accounts.signIn(google("sam")))
        server.fault = null
        server.offline = IOException("cut")
        assertEquals(AccountProblem.OFFLINE, accounts.signIn(google("sam")))
        server.offline = null
        box.broken = true
        assertEquals(AccountProblem.NOT_SAVED, accounts.signIn(google("sam")))
        assertEquals(AccountState.SignedOut(), accounts.state.value)
        assertTrue("the server's session is ended again", server.sessions.isEmpty())
    }

    @Test
    fun `changing accounts keeps the old one until the new one is in`() = runTest {
        val accounts = accounts()
        accounts.signIn(google("sam"))
        server.offline = IOException("cut")
        accounts.signIn(google("robin"))
        assertEquals("id-sam", accounts.id)
        server.offline = null
        accounts.signIn(google("robin"))
        assertEquals("id-robin", accounts.id)
        assertEquals("only Robin's session is left", listOf("id-robin"), server.sessions.values.map { it.user })
        assertEquals("id-robin", accounts().id)
    }

    @Test
    fun `signing out works at once, also offline`() = runTest {
        val accounts = accounts()
        accounts.signIn(google("sam"))
        accounts.signOut()
        assertEquals(AccountState.SignedOut(), accounts.state.value)
        assertTrue(server.sessions.isEmpty())
        accounts.signIn(google("sam"))
        server.offline = UnknownHostException()
        accounts.signOut()
        assertEquals(AccountState.SignedOut(), accounts.state.value)
        assertFalse(file.exists())
        assertEquals("the account itself stays", setOf("id-sam"), server.users)
    }

    @Test
    fun `the library is told whose account is gone, and never when somebody only signs out`() = runTest {
        val accounts = accounts()
        accounts.signIn(google("sam"))
        accounts.signOut()
        assertEquals(emptyList<String>(), forgotten)
        accounts.signIn(google("sam"))
        assertNull(accounts.deleteAccount())
        assertEquals(listOf("id-sam"), forgotten)
    }

    @Test
    fun `a token is lent only for the account that is signed in`() = runTest {
        val accounts = accounts()
        assertEquals(401, (accounts.token("id-sam", renewed = false) as Reply.Denied).status)
        accounts.signIn(google("sam"))
        val first = (accounts.token("id-sam", renewed = false) as Reply.Given).value
        assertEquals("kept while it is good", first, (accounts.token("id-sam", renewed = false) as Reply.Given).value)
        assertNotEquals("and renewed when asked", first, (accounts.token("id-sam", renewed = true) as Reply.Given).value)
        assertEquals(401, (accounts.token("id-robin", renewed = false) as Reply.Denied).status)
    }

    @Test
    fun `deleting removes only this account, and then this phone's sign-in`() = runTest {
        val accounts = accounts()
        accounts.signIn(google("robin"))
        accounts.signIn(google("sam"))
        clock.advance(2.hours)
        assertNull(accounts.deleteAccount())
        assertEquals(setOf("id-robin"), server.users)
        assertEquals(AccountState.SignedOut(), accounts.state.value)
        assertFalse(file.exists())
        assertEquals("no id is ever sent", "", server.bodies.last())
        assertEquals(AccountProblem.ENDED, accounts.deleteAccount())
    }

    @Test
    fun `a deletion is never called done when it wasn't`() = runTest {
        val accounts = accounts()
        accounts.signIn(google("sam"))
        for (fault in listOf(500 to """{"error":"not_deleted"}""", 404 to "{}", 200 to """{"deleted":false}""", 200 to "{}", 200 to "<html>")) {
            server.fault = fault
            assertEquals("$fault", AccountProblem.NOT_DELETED, accounts.deleteAccount())
        }
        server.fault = null
        server.offline = UnknownHostException()
        assertEquals("never sent", AccountProblem.OFFLINE, accounts.deleteAccount())
        server.offline = null
        assertEquals("still signed in", "id-sam", accounts.id)
        assertEquals(setOf("id-sam"), server.users)
    }

    @Test
    fun `when only the answer is lost, the server is asked what is true`() = runTest {
        val accounts = accounts()
        accounts.signIn(google("sam"))
        server.loseDeletion = Server.Lost.BEFORE
        assertEquals(AccountProblem.UNSURE_DELETED, accounts.deleteAccount())
        assertEquals("id-sam", accounts.id)
        server.loseDeletion = Server.Lost.AFTER
        assertNull("it was gone", accounts.deleteAccount())
        assertEquals(AccountState.SignedOut(), accounts.state.value)
    }

    @Test
    fun `a build without accounts asks nobody`() = runTest {
        for (config in listOf(AccountConfig("", "", ""), AccountConfig("http://project.test", "k", "c"), AccountConfig("https://project.test", "k", ""))) {
            val accounts = accounts(config)
            assertEquals(AccountState.NotSetUp, accounts.state.value)
            accounts.check()
            accounts.signOut()
        }
        assertTrue(server.asked.isEmpty())
    }

    @Test
    fun `a sign-in is never sent to another project, and secrets don't print`() = runTest {
        accounts().signIn(google("sam"))
        val asked = server.asked.size
        project = "https://other.test"
        val other = accounts()
        assertEquals(AccountState.SignedOut(), other.state.value)
        other.check()
        assertEquals(asked, server.asked.size)
        val session = AccountSession("p", "secret", "secret", 0, SavedUser("secret"))
        listOf(session, session.user, GoogleIdentity("secret", "secret")).forEach { assertFalse("secret" in it.toString()) }
    }

    /** The app's own HTTP engine and a real connection: what arrives is what Supabase would read. */
    @Test
    fun `the request arrives whole over a real connection`() {
        val arrived = mutableListOf<String>()
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { socket ->
            val answering = thread {
                socket.accept().use { client ->
                    val reader = client.getInputStream().bufferedReader()
                    generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.forEach { arrived += it }
                    val length = arrived.first { it.startsWith("Content-Length", ignoreCase = true) }.substringAfter(':').trim().toInt()
                    arrived += String(CharArray(length).also { reader.read(it) })
                    client.getOutputStream().write("HTTP/1.1 400 Bad\r\nContent-Length: 26\r\nConnection: close\r\n\r\n{\"error_code\":\"bad_token\"}".toByteArray())
                }
            }
            val config = AccountConfig("http://127.0.0.1:${socket.localPort}", "publishable", "web-client")
            val reply = runBlocking { SupabaseAuth(createHttpClient(OkHttp.create(), networkJson()), networkJson(), config, clock).signIn(google("sam")) }
            answering.join(5_000)
            assertEquals(400 to "bad_token", (reply as Reply.Denied).run { status to code })
        }
        assertEquals("POST /auth/v1/token?grant_type=id_token HTTP/1.1", arrived.first())
        assertTrue(arrived.any { it.equals("apikey: publishable", ignoreCase = true) })
        assertTrue(arrived.any { it.startsWith("Content-Type: application/json", ignoreCase = true) })
        assertEquals("""{"provider":"google","id_token":"google:sam","nonce":"nonce"}""", arrived.last())
    }

    /** Supabase's Auth and Melofy's function, as far as Melofy uses them. */
    private class Server {
        class Session(val user: String, var access: String)
        enum class Lost { BEFORE, AFTER }

        val users = LinkedHashSet<String>()
        /** By refresh token. */
        val sessions = LinkedHashMap<String, Session>()
        val asked = mutableListOf<String>()
        val bodies = mutableListOf<String>()
        var offline: IOException? = null
        var fault: Pair<Int, String>? = null
        var loseDeletion: Lost? = null
        private var made = 0

        suspend fun answer(scope: MockRequestHandleScope, request: HttpRequestData): HttpResponseData {
            offline?.let { throw it }
            val path = request.url.encodedPath
            asked += path
            val body = request.body.toByteArray().decodeToString().also { bodies += it }
            assertEquals("publishable", request.headers["apikey"])
            fault?.let { (status, text) -> return scope.respond(text, HttpStatusCode.fromValue(status)) }
            val token = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")
            return when (path) {
                "/auth/v1/token" -> if (request.url.parameters["grant_type"] == "id_token") {
                    val name = Regex("google:(\\w+)").find(body)?.groupValues?.get(1) ?: return scope.no(400, "bad_id_token")
                    users += "id-$name"
                    scope.start("id-$name")
                } else {
                    val old = sessions.remove(Regex("refresh-\\d+").find(body)!!.value) ?: return scope.no(400, "refresh_token_not_found")
                    scope.start(old.user)
                }
                "/auth/v1/user" -> who(token, scope)?.let { return it } ?: scope.ok(user(owner(token)))
                "/auth/v1/logout" -> { sessions.values.removeAll { it.access == token }; scope.respond("", HttpStatusCode.NoContent) }
                "/functions/v1/delete-account" -> {
                    if (loseDeletion == Lost.BEFORE) throw IOException("cut").also { loseDeletion = null }
                    who(token, scope)?.let { return it }
                    val id = owner(token)
                    users -= id
                    if (loseDeletion == Lost.AFTER) throw IOException("cut")
                    scope.ok("""{"deleted":true}""")
                }
                else -> error(path)
            }
        }

        private fun owner(token: String?) = token!!.substringAfter(':')

        /** The refusal, or null when the token is good. Users are looked up first, as Supabase does. */
        private fun who(token: String?, scope: MockRequestHandleScope): HttpResponseData? = when {
            owner(token) !in users -> scope.no(403, "user_not_found")
            sessions.isEmpty() -> scope.no(403, "session_not_found")
            sessions.values.none { it.access == token } -> scope.no(403, "bad_jwt")
            else -> null
        }

        private fun MockRequestHandleScope.start(id: String): HttpResponseData {
            if (id !in users) return no(400, "refresh_token_not_found")
            made++
            sessions["refresh-$made"] = Session(id, "access-$made:$id")
            return ok("""{"access_token":"access-$made:$id","token_type":"bearer","expires_in":3600,"refresh_token":"refresh-$made","user":${user(id)}}""")
        }

        private fun user(id: String): String {
            val name = id.removePrefix("id-")
            if (name == "quiet") return """{"id":"$id","email":"","user_metadata":{"full_name":" ","avatar_url":"http://not.secure"}}"""
            val shown = name.replaceFirstChar { it.uppercase() }
            return """{"id":"$id","email":"$name@melofy.test","created_at":"2026-12-24T10:00:00.123456Z","user_metadata":{"full_name":"$shown","avatar_url":"https://pictures.test/$name"}}"""
        }

        private fun MockRequestHandleScope.ok(text: String) = respond(text, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        private fun MockRequestHandleScope.no(status: Int, code: String) = respond("""{"code":"$code","message":"x"}""", HttpStatusCode.fromValue(status))
    }
}
