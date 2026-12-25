package com.opentune.app.provider.opensubsonic

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ConnectProblem
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.SourceFormat
import com.opentune.app.provider.api.FallbackPlaybackCapability
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.testing.FakePlaybackProvider
import com.opentune.app.testing.InMemoryPlaybackProviderSettingsRepository
import com.opentune.app.testing.InMemoryProviderSettingsRepository
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import java.io.File
import java.io.IOException
import javax.net.ssl.SSLHandshakeException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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

@OptIn(ExperimentalCoroutinesApi::class)
class OpenSubsonicProviderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val asked = mutableListOf<Url>()
    private var answer = """{"status":"ok"}"""
    private var status = HttpStatusCode.OK
    private var offline = false
    private var untrusted = false
    private val http = createHttpClient(
        MockEngine { request ->
            asked += request.url
            if (offline) throw IOException("no connection to ${request.url}")
            if (untrusted) throw IOException("wrapped", SSLHandshakeException("no trusted certificate for ${request.url}"))
            respond("""{"subsonic-response":$answer}""", status)
        },
        networkJson(),
    )
    private val client = SubsonicClient(http, networkJson())
    private val accounts by lazy { ServerAccounts(File(folder.root, "account"), FlippingBox(), UnconfinedTestDispatcher()) }
    private val server by lazy { OpenSubsonicServer(accounts, client) }
    private val provider by lazy { OpenSubsonicProvider(accounts, client, SubsonicLibrary(accounts, client)) { playsFlac } }
    private var playsFlac = true
    private val account = ServerAccount("https://music.test/nav", "sam", "sesame")
    private val ref = ProviderRef(OpenSubsonicProvider.ID, "${account.key}/42")

    private suspend fun connect() {
        assertNull(server.connect("music.test/nav", " sam ", "sesame"))
        asked.clear()
    }

    private fun song(suffix: String = "flac", bitRate: Int? = 900, size: Long = 5_000) {
        answer = """{"status":"ok","song":{"id":"42","title":"Hollow","suffix":"$suffix","contentType":"audio/$suffix","size":$size,"bitRate":$bitRate}}"""
    }

    private suspend fun urlFor(quality: AudioQuality) = Url((provider.resolve(ref, quality) as AppResult.Success).value.uri)

    @Test
    fun `the password is never sent, and every request is signed anew`() = runTest {
        // The protocol's own example.
        assertEquals("26719a1196d2a940705a59634eb18eab", digest("MD5", "sesame" + "c19b2d"))
        connect()
        repeat(2) { provider.checkHealth() }
        asked.forEach { url ->
            assertEquals("https://music.test/nav/rest/ping.view", url.toString().substringBefore('?'))
            assertEquals("sam", url.parameters["u"])
            assertEquals(digest("MD5", "sesame" + url.parameters["s"]), url.parameters["t"])
            assertNull(url.parameters["p"])
            assertFalse("sesame" in url.toString())
        }
        assertNotEquals(asked[0].parameters["s"], asked[1].parameters["s"])
    }

    @Test
    fun `connecting says what is wrong and keeps nothing that doesn't work`() = runTest {
        suspend fun problemWith(code: Int): ConnectProblem? {
            answer = """{"status":"failed","error":{"code":$code,"message":"no"}}"""
            return server.connect("music.test", "sam", "sesame")
        }
        assertEquals(ConnectProblem.WRONG_SIGN_IN, problemWith(40))
        assertEquals(ConnectProblem.OTHER_SIGN_IN, problemWith(41))
        assertEquals(ConnectProblem.OTHER_SIGN_IN, problemWith(42))
        assertEquals(ConnectProblem.NOT_A_MUSIC_SERVER, problemWith(0))
        status = HttpStatusCode.NotFound
        assertEquals(ConnectProblem.NOT_A_MUSIC_SERVER, server.connect("music.test", "sam", "sesame"))
        offline = true
        assertEquals(ConnectProblem.UNREACHABLE, server.connect("music.test", "sam", "sesame"))
        offline = false
        untrusted = true
        assertEquals(ConnectProblem.NOT_TRUSTED, server.connect("music.test", "sam", "sesame"))
        asked.clear()
        assertEquals(ConnectProblem.NO_SIGN_IN, server.connect("music.test", " ", "sesame"))
        assertEquals(ConnectProblem.NO_SIGN_IN, server.connect("music.test", "sam", ""))
        assertEquals(ConnectProblem.NOT_SECURE, server.connect("http://music.test", "sam", "sesame"))
        assertEquals(ConnectProblem.BAD_ADDRESS, server.connect("", "sam", "sesame"))
        assertTrue("nothing was sent", asked.isEmpty())
        assertNull(server.server.first())
    }

    @Test
    fun `songs come with everything the matcher and the screens use, and no sign-in`() = runTest {
        connect()
        answer = """{"status":"ok","searchResult3":{"song":[
            {"id":"42","title":"Hollow","artist":"A & B","artists":[{"id":"1","name":"A"},{"name":"B"}],"album":"Deep","duration":201,"coverArt":"al-4 2","isrc":["GBAYE0601498"]},
            {"id":"43","title":"Plain","artist":"C"}, {"id":"44","title":" "}, {"title":"No id"}, {"id":"45","title":"Film","isVideo":true}]}}"""
        val songs = provider.search("hollow", setOf(SearchType.SONG), 10).getOrNull()!!.songs
        assertEquals(listOf("Hollow", "Plain"), songs.map { it.title })
        val hollow = songs.first()
        assertEquals(ref, hollow.ref)
        assertEquals(listOf("A", "B"), hollow.artists.map { it.name })
        assertEquals("Deep", hollow.album?.title)
        assertEquals(201.seconds, hollow.duration)
        assertEquals("GBAYE0601498", hollow.isrc)
        assertEquals("opensubsonic-cover://${account.key}/al-4+2", hollow.artwork?.url)
        assertEquals("10", asked.single().parameters["songCount"])
        assertEquals("0", asked.single().parameters["artistCount"])
    }

    @Test
    fun `a connected server is only as good as its answer now`() = runTest {
        assertEquals(ConnectProblem.NO_SIGN_IN, server.check())
        connect()
        assertNull(server.check())
        answer = """{"status":"failed","error":{"code":40}}"""
        assertEquals(ConnectProblem.WRONG_SIGN_IN, server.check())
        untrusted = true
        assertEquals(ConnectProblem.NOT_TRUSTED, server.check())
        assertEquals("a song that can't be reached is a network problem", AppResult.Failure(AppError.Network), provider.resolve(ref, AudioQuality.HIGH))
        assertEquals("sam", server.server.first()?.username)
    }

    @Test
    fun `what the server says of its file comes along, with whether it is sent`() = runTest {
        suspend fun said(quality: AudioQuality) = (provider.resolve(ref, quality) as AppResult.Success).value.sourceFormat
        connect()
        answer = """{"status":"ok","song":{"id":"42","title":"Hollow","suffix":"flac","bitRate":2800,"bitDepth":24,"samplingRate":96000}}"""
        val file = SourceFormat("FLAC", 24, 96_000, 2_800_000)
        assertEquals(file, said(AudioQuality.LOSSLESS))
        assertEquals(file.copy(isSentAsItIs = false), said(AudioQuality.HIGH))
        // What isn't said, or is said as 0, is unknown.
        answer = """{"status":"ok","song":{"id":"42","title":"Hollow","suffix":"mp3","bitDepth":0,"samplingRate":0,"bitRate":0}}"""
        assertEquals(SourceFormat("MP3"), said(AudioQuality.LOSSLESS))
        answer = """{"status":"ok","song":{"id":"42","title":"Hollow"}}"""
        assertEquals(SourceFormat(isSentAsItIs = false), said(AudioQuality.LOSSLESS))
    }

    @Test
    fun `covers are signed only when they are loaded`() = runTest {
        connect()
        val covers = SignedCovers(accounts, client)
        val signed = Url(covers.resolve(ServerCover(account.key, "al-4 2").toUrl())!!)
        assertEquals("al-4 2", signed.parameters["id"])
        assertEquals("sam", signed.parameters["u"])
        assertEquals("https://img.test/a.jpg", covers.resolve("https://img.test/a.jpg"))
        assertNull("another server's", covers.resolve(ServerCover("other", "1").toUrl()))
        accounts.forget()
        assertNull(covers.resolve(ServerCover(account.key, "1").toUrl()))
    }

    @Test
    fun `lossless is the file itself, and lower qualities are made from it`() = runTest {
        connect()
        song("flac", 900)
        assertEquals("raw", urlFor(AudioQuality.LOSSLESS).parameters["format"])
        assertNull(urlFor(AudioQuality.LOSSLESS).parameters["maxBitRate"])
        mapOf(AudioQuality.HIGH to "320", AudioQuality.NORMAL to "192", AudioQuality.LOW to "96").forEach { (quality, rate) ->
            val url = urlFor(quality)
            assertEquals("mp3" to rate, url.parameters["format"] to url.parameters["maxBitRate"])
            assertEquals("42", url.parameters["id"])
        }
    }

    @Test
    fun `a file that is small enough is never made worse`() = runTest {
        connect()
        song("opus", 128)
        assertEquals("raw", urlFor(AudioQuality.HIGH).parameters["format"])
        assertEquals("raw", urlFor(AudioQuality.NORMAL).parameters["format"])
        assertEquals("mp3", urlFor(AudioQuality.LOW).parameters["format"])
    }

    @Test
    fun `a format Android can't play is always made into one it can`() = runTest {
        connect()
        listOf("ape" to 800, "wma" to 128, "m4a" to 950).forEach { (suffix, rate) ->
            song(suffix, rate)
            assertEquals(suffix, "mp3" to "320", urlFor(AudioQuality.LOSSLESS).let { it.parameters["format"] to it.parameters["maxBitRate"] })
        }
        song("m4a", 256)
        assertEquals("raw", urlFor(AudioQuality.LOSSLESS).parameters["format"])
    }

    @Test
    fun `a phone without a FLAC decoder is given an MP3, to play and to keep`() = runTest {
        connect()
        playsFlac = false
        song("flac", 900)
        assertEquals("mp3" to "320", urlFor(AudioQuality.LOSSLESS).let { it.parameters["format"] to it.parameters["maxBitRate"] })
        assertEquals("mp3", (provider.offline(ref) as AppResult.Success).value.extension)
        song("mp3", 192)
        assertEquals("raw", urlFor(AudioQuality.LOSSLESS).parameters["format"])
    }

    @Test
    fun `keeping a song asks for the file itself when it can be played`() = runTest {
        connect()
        song("flac", 900, size = 31_000_000)
        val file = (provider.offline(ref) as AppResult.Success).value
        assertEquals(Triple("flac", 31_000_000L, true), Triple(file.extension, file.size, file.resumable))
        assertFalse("the address isn't printed", "music.test" in file.toString())
        song("ape", 900)
        val made = (provider.offline(ref) as AppResult.Success).value
        assertEquals(Triple("mp3", null, false), Triple(made.extension, made.size, made.resumable))
    }

    @Test
    fun `only songs of the connected server are asked for`() = runTest {
        assertEquals(AppResult.Failure(AppError.NotFound), provider.resolve(ref, AudioQuality.HIGH))
        connect()
        val foreign = ProviderRef(OpenSubsonicProvider.ID, "0000/42")
        assertEquals(AppResult.Failure(AppError.NotFound), provider.resolve(foreign, AudioQuality.HIGH))
        assertTrue(asked.isEmpty())
        answer = """{"status":"failed","error":{"code":70}}"""
        assertEquals(AppResult.Failure(AppError.NotFound), provider.resolve(ref, AudioQuality.HIGH))
    }

    @Test
    fun `errors never hold the signed address`() = runTest {
        connect()
        offline = true
        assertEquals(AppResult.Failure(AppError.Network), provider.resolve(ref, AudioQuality.HIGH))
        assertTrue(provider.checkHealth() is ProviderHealth.Unavailable)
        offline = false
        answer = "nonsense"
        assertEquals(AppResult.Failure(AppError.Unexpected(SubsonicClient.NOT_UNDERSTOOD)), provider.resolve(ref, AudioQuality.HIGH))
    }

    @Test
    fun `without a sign-in it is nowhere, and YouTube's place never changes`() = runTest {
        val other = FakePlaybackProvider("youtube")
        val playback = PlaybackProviderRegistry(setOf(other, provider), InMemoryPlaybackProviderSettingsRepository())
        val catalogue = ProviderRegistry(setOf(provider), InMemoryProviderSettingsRepository())
        assertEquals(listOf("youtube"), playback.providers.first().map { it.id.value })
        assertEquals(listOf(other), playback.enabledProviders())
        assertTrue(catalogue.providers.first().isEmpty() && catalogue.enabledProviders().isEmpty())
        connect()
        val both = playback.providers.first()
        assertEquals(setOf("youtube", "opensubsonic"), both.map { it.id.value }.toSet())
        assertEquals(listOf("opensubsonic"), both.filter { it.lossless && it.offline }.map { it.id.value })
        assertEquals(listOf(provider), catalogue.enabledProviders())
        server.disconnect()
        assertEquals(listOf(other), playback.enabledProviders())
        assertFalse("never a stand-in for another source", (provider as Any) is FallbackPlaybackCapability)
    }
}
