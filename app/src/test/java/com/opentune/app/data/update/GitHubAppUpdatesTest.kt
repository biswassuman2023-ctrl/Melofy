package com.opentune.app.data.update

import com.opentune.app.data.preferences.settingsFile
import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import com.opentune.app.domain.model.UpdateCheck
import com.opentune.app.domain.model.UpdateProblem
import com.opentune.app.domain.model.UpdateStage
import com.opentune.app.testing.MutableClock
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The whole way from GitHub's answer to Android's installer, with neither of them there. */
class GitHubAppUpdatesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = MutableClock()
    private val apk = ByteArray(300_000) { (it % 251).toByte() }
    private var sent = apk
    private var latest = "1.1"
    private var isUp = true
    private var room = Long.MAX_VALUE
    private val asked = mutableListOf<String>()
    private val opened = mutableListOf<File>()
    private var accepts = true
    private val folder by lazy { File(tmp.root, "updates") }
    private val settings by lazy { UpdateSettings(settingsFile(scope) { File(tmp.root, "app_updates.preferences_pb") }, networkJson()) }

    private val http = createHttpClient(
        MockEngine { request ->
            asked += request.url.toString()
            assertTrue(request.headers[HttpHeaders.UserAgent].orEmpty().startsWith("Melofy v1."))
            when {
                !isUp -> throw IOException("No connection")
                request.url.toString() == ReleaseFeed.LATEST -> respond(answer(), headers = headersOf(HttpHeaders.ContentType, "application/json"))
                request.url.toString() == ReleaseFeed.FILES + "v$latest/Melofy-$latest.apk" -> respond(sent)
                else -> respondError(HttpStatusCode.NotFound)
            }
        },
        networkJson(),
    )

    private val installer = object : UpdateInstaller {
        override fun accepts(file: File) = accepts
        override fun isAllowed() = true
        override fun open(file: File) = opened.add(file)
    }

    private fun app(version: String = "1.0") = GitHubAppUpdates(http, settings, installer, folder, version, clock, scope, Dispatchers.IO) { room }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `a newer version is told of, and GitHub isn't asked again that day`() = runBlocking {
        val app = app()
        assertTrue(app.check(asked = false))
        assertEquals("1.1", app.state.value.update?.version)
        assertEquals(listOf("Better"), app.state.value.update?.notes)
        assertTrue(app.check(asked = false))
        assertEquals(1, asked.size)
        clock.advance(25.hours)
        app.check(asked = false)
        assertEquals(2, asked.size)
    }

    @Test
    fun `the newest version has nothing to tell`() = runBlocking {
        val app = app("1.1")
        assertFalse(app.check(asked = true))
        assertNull(app.state.value.update)
        assertEquals(UpdateCheck.UP_TO_DATE, app.state.value.check)
    }

    @Test
    fun `turned off, nobody is asked until the user does`() = runBlocking {
        val app = app()
        app.setLooksByItself(false)
        assertFalse(app.check(asked = false))
        assertTrue(asked.isEmpty())
        assertTrue(app.check(asked = true))
        assertFalse(app.check(asked = false))
    }

    @Test
    fun `put off, it keeps quiet for three days, but not about a newer one`() = runBlocking {
        val app = app()
        assertTrue(app.check(asked = false))
        app.later()
        assertFalse(app.check(asked = false))
        assertTrue(app.check(asked = true))
        latest = "1.2"
        clock.advance(25.hours)
        assertTrue(app.check(asked = false))
        app.later()
        clock.advance(4.days)
        assertTrue(app.check(asked = false))
    }

    @Test
    fun `without a connection it says so only when asked, and doesn't ask on and on`() = runBlocking {
        isUp = false
        val app = app()
        assertFalse(app.check(asked = false))
        assertEquals(UpdateCheck.FAILED, app.state.value.check)
        app.check(asked = false)
        assertEquals(1, asked.size)
        isUp = true
        clock.advance(2.hours)
        assertTrue(app.check(asked = false))
    }

    @Test
    fun `the update is fetched whole, kept for the next start, and handed to Android`() = runBlocking {
        val app = app()
        app.check(asked = false)
        assertEquals(UpdateStage.Ready, app.fetched())
        app.install()
        assertEquals("Melofy-1.1.apk", opened.single().name)
        assertTrue(opened.single().readBytes().contentEquals(apk))
        val next = app()
        assertTrue(next.check(asked = false))
        assertEquals(UpdateStage.Ready, next.state.value.stage)
        assertEquals(1, folder.listFiles()?.size)
    }

    @Test
    fun `after the update its file is gone`() = runBlocking {
        app().run { check(asked = false); fetched() }
        val updated = GitHubAppUpdates(http, settings, installer, folder, "1.1", clock, scope, Dispatchers.IO) { room }
        assertFalse(updated.check(asked = false))
        assertNull(updated.state.value.update)
        assertEquals(0, folder.listFiles()?.size)
    }

    @Test
    fun `a changed, cut or foreign file is never installed`() = runBlocking {
        val app = app()
        app.check(asked = false)
        sent = apk.copyOf().also { it[1000] = 1 }
        assertEquals(UpdateStage.Failed(UpdateProblem.DAMAGED), app.fetched())
        sent = apk.copyOf(1000)
        assertEquals(UpdateStage.Failed(UpdateProblem.CONNECTION), app.fetched())
        sent = apk + apk
        assertEquals(UpdateStage.Failed(UpdateProblem.DAMAGED), app.fetched())
        sent = apk
        accepts = false
        assertEquals(UpdateStage.Failed(UpdateProblem.DAMAGED), app.fetched())
        app.install()
        assertTrue(opened.isEmpty())
        assertEquals(0, folder.listFiles()?.size)
    }

    @Test
    fun `a file changed after it was fetched isn't installed`() = runBlocking {
        val app = app()
        app.check(asked = false)
        app.fetched()
        File(folder, "Melofy-1.1.apk").writeBytes(ByteArray(apk.size))
        app.install()
        assertTrue(opened.isEmpty())
        assertEquals(UpdateStage.Failed(UpdateProblem.DAMAGED), app.state.value.stage)
    }

    @Test
    fun `a full phone and a lost connection are told apart`() = runBlocking {
        val app = app()
        app.check(asked = false)
        room = 1_000
        assertEquals(UpdateStage.Failed(UpdateProblem.NO_SPACE), app.fetched())
        room = Long.MAX_VALUE
        isUp = false
        assertEquals(UpdateStage.Failed(UpdateProblem.CONNECTION), app.fetched())
        isUp = true
        assertEquals(UpdateStage.Ready, app.fetched())
    }

    private suspend fun GitHubAppUpdates.fetched(): UpdateStage {
        download()
        return withTimeout(10_000) { state.first { it.stage !is UpdateStage.Downloading }.stage }
    }

    private fun answer(): String {
        val sha = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
        return """{"tag_name":"v$latest","body":"## What's new\n- Better","draft":false,"prerelease":false,"other":1,"assets":[
            {"name":"Melofy-$latest.apk","size":${apk.size},"digest":"sha256:$sha","browser_download_url":"${ReleaseFeed.FILES}v$latest/Melofy-$latest.apk"}]}"""
    }
}
