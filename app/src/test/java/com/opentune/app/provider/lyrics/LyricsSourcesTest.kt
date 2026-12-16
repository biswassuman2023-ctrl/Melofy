package com.opentune.app.provider.lyrics

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import com.opentune.app.domain.model.LyricsRequest
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.provider.api.LyricsAnswer
import com.opentune.app.provider.api.LyricsFormat
import com.opentune.app.testing.MutableClock
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** LRCLIB and Unison against canned answers in their documented shapes. The songs and words are made up. */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsSourcesTest {
    private val clock = MutableClock()
    private val asked = mutableListOf<HttpRequestData>()
    private val request = LyricsRequest(SongId("bus"), "Night Bus Home", "Low Signal", "Late Lines", 232.seconds)
    private val video = setOf(ProviderRef(ProviderId("youtube"), "abc_DEF-123"))

    private fun http(answer: (HttpRequestData) -> Reply) = LyricsHttp(
        createHttpClient(
            MockEngine { call ->
                asked += call
                val reply = answer(call)
                respond(reply.body, reply.status, headersOf(HttpHeaders.ContentType to listOf("application/json"), *reply.headers))
            },
            networkJson(),
        ),
        "Melofy v1.0 (https://example.com)",
        clock,
    )

    private class Reply(val body: String, val status: HttpStatusCode = HttpStatusCode.OK, vararg val headers: Pair<String, List<String>>)

    private fun record(
        title: String = "Night Bus Home",
        duration: Double = 232.0,
        synced: String? = "[00:01.00]one",
        plain: String? = "one",
        file: String? = null,
        instrumental: Boolean = false,
    ) = """{"id":1,"trackName":"$title","artistName":"Low Signal","albumName":"Late Lines","duration":$duration,"instrumental":$instrumental,
        "hasWordSync":${file != null},"plainLyrics":${plain.json()},"syncedLyrics":${synced.json()},"lyricsfile":${file.json()},"new":[1]}"""

    private fun String?.json() = if (this == null) "null" else "\"$this\""

    private val missing = Reply("""{"statusCode":404,"name":"TrackNotFound"}""", HttpStatusCode.NotFound)

    @Test
    fun `LRCLIB is asked for the exact recording, with Melofy's name`() = runTest {
        val found = LrcLibProvider(http { Reply(record()) }).find(request, video)
        assertEquals(listOf(LyricsFormat.LRC, LyricsFormat.PLAIN), found.words().documents.map { it.format })
        val call = asked.single()
        assertEquals("/api/get", call.url.encodedPath)
        assertEquals("232", call.url.parameters["duration"])
        assertEquals("Melofy v1.0 (https://example.com)", call.headers[HttpHeaders.UserAgent])
        assertTrue("nothing about the song's own source is sent", "abc_DEF" !in call.url.toString())
    }

    @Test
    fun `LRCLIB is searched when it has no exact record, and only the same recording counts`() = runTest {
        val provider = LrcLibProvider(
            http { call ->
                if (call.url.encodedPath == "/api/get") {
                    missing
                } else {
                    Reply(
                        "[${record("Night Bus Home (Live)", file = "live")},${record(duration = 260.0, file = "long")}," +
                            "${record(duration = 234.0, synced = "far")},${record(duration = 231.0, synced = "near")}]",
                    )
                }
            },
        )
        assertEquals("near", provider.find(request, video).words().documents.first().text)
        assertEquals(listOf("/api/get", "/api/search"), asked.map { it.url.encodedPath })
    }

    @Test
    fun `timed words beat timed lines in a search`() = runTest {
        val provider = LrcLibProvider(http { Reply("[${record()},${record(duration = 233.0, file = "words")}]") })
        val words = provider.find(request.copy(album = null), video).words()
        assertEquals(LyricsFormat.LYRICSFILE, words.documents.first().format)
        assertEquals("without an album only the search is used", listOf("/api/search"), asked.map { it.url.encodedPath })
    }

    @Test
    fun `an instrumental is said to be one`() = runTest {
        val provider = LrcLibProvider(http { Reply(record(synced = null, plain = null, instrumental = true)) })
        assertEquals(AppResult.Success(LyricsAnswer.Instrumental), provider.find(request, video))
    }

    @Test
    fun `without a length or an artist LRCLIB isn't asked`() = runTest {
        val provider = LrcLibProvider(http { Reply(record()) })
        assertEquals(notFound, provider.find(request.copy(duration = null), video))
        assertEquals(notFound, provider.find(request.copy(artist = null), video))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `a title's video words aren't searched for`() {
        assertEquals("Hollow", "Hollow (Official Video)".withoutVideoWords())
        assertEquals("Hollow", "Hollow [Lyric Video]".withoutVideoWords())
        assertEquals("Hollow (Live)", "Hollow (Live)".withoutVideoWords())
        assertEquals("(Audio)", "(Audio)".withoutVideoWords())
    }

    @Test
    fun `Unison is asked by video and its contributor credited`() = runTest {
        val found = UnisonProvider(http { Reply(unison()) }).find(request, video).words()
        assertEquals("abc_DEF-123", asked.single().url.parameters["v"])
        assertEquals(LyricsFormat.TTML, found.documents.single().format)
        assertEquals("https://unison.betterlyrics.org/song/abc_DEF-123", found.credit.sourceUrl)
        assertEquals("Ada", found.credit.contributor)
        assertEquals("https://unison.betterlyrics.org/curator/key%2F1", found.credit.contributorUrl)
    }

    @Test
    fun `Unison's words from another video must name the same version`() = runTest {
        assertTrue(UnisonProvider(http { Reply(unison(videoId = "other")) }).find(request, video) is AppResult.Success)
        assertEquals(notFound, UnisonProvider(http { Reply(unison(videoId = "other", song = "Night Bus Home (Live)")) }).find(request, video))
        assertEquals(notFound, UnisonProvider(http { Reply(unison(videoId = "other", song = "Hollow")) }).find(request, video))
    }

    @Test
    fun `a song from elsewhere isn't asked of Unison`() = runTest {
        assertEquals(notFound, UnisonProvider(http { Reply(unison()) }).find(request, setOf(ProviderRef(ProviderId("other"), "x"))))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `missing, broken and refused are told apart`() = runTest {
        assertEquals(notFound, UnisonProvider(http { missing }).find(request, video))
        assertEquals(AppResult.Failure(AppError.Network), UnisonProvider(http { Reply("", HttpStatusCode.BadGateway) }).find(request, video))
        assertTrue((UnisonProvider(http { Reply("<html>") }).find(request, video) as AppResult.Failure).error is AppError.Unexpected)
    }

    @Test
    fun `a short wait is sat out once`() = runTest {
        var calls = 0
        val provider = UnisonProvider(http { if (calls++ == 0) busy("1") else Reply(unison()) })
        assertTrue(provider.find(request, video) is AppResult.Success)
        assertTrue("waited $currentTime", currentTime in 1_000..2_000)
        assertEquals(2, asked.size)
    }

    @Test
    fun `during a long wait nothing is sent`() = runTest {
        var busy = true
        val provider = UnisonProvider(http { if (busy) busy("120") else Reply(unison()) })
        assertEquals(AppResult.Failure(AppError.Network), provider.find(request, video))
        busy = false
        clock.advance(1.minutes)
        assertEquals(AppResult.Failure(AppError.Network), provider.find(request, video))
        assertEquals("the second time wasn't sent", 1, asked.size)
        clock.advance(3.minutes)
        assertTrue(provider.find(request, video) is AppResult.Success)
    }

    private fun busy(wait: String) = Reply("{}", HttpStatusCode.ServiceUnavailable, HttpHeaders.RetryAfter to listOf(wait))

    private fun unison(videoId: String = "abc_DEF-123", song: String = "Night Bus Home") =
        """{"success":true,"data":{"id":7,"videoId":"$videoId","song":"$song","artist":"Low Signal","lyrics":"<tt/>","format":"ttml",
        "syncType":"richsync","submitter":{"displayName":" Ada ","keyId":"key/1"}}}"""

    private fun AppResult<LyricsAnswer>.words() = (this as AppResult.Success).value as LyricsAnswer.Words

    private val notFound = AppResult.Failure(AppError.NotFound)
}
