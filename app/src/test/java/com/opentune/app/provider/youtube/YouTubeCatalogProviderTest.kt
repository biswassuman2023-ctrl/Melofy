package com.opentune.app.provider.youtube

import com.metrolist.innertubex.InnerTube
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.CatalogCapability
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.capabilities
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class YouTubeCatalogProviderTest {

    private val requests = mutableListOf<RecordedRequest>()

    /** Answers a request; the default serves the saved fixtures by endpoint. */
    private var answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { request ->
        when {
            request.url.encodedPath.endsWith("/search") -> json(YouTubeFixtures.read(YouTubeFixtures.SONGS_BOHEMIAN_RHAPSODY))
            request.url.encodedPath.endsWith("/get_search_suggestions") -> json(YouTubeFixtures.read(YouTubeFixtures.SUGGESTIONS_BOHEM))
            else -> respond("unexpected", HttpStatusCode.NotFound)
        }
    }

    private fun TestScope.provider(): YouTubeCatalogProvider {
        val engine = MockEngine { request ->
            requests += RecordedRequest(request.url.encodedPath, request.body.toByteArray().decodeToString())
            answer(request)
        }
        val innerTube = InnerTube(httpClient = createYouTubeHttpClient(engine))
        return YouTubeCatalogProvider(innerTube, StandardTestDispatcher(testScheduler))
    }

    @Test
    fun `searches YouTube Music songs and maps the results`() = runTest {
        val result = provider().search("  Bohemian Rhapsody ", setOf(SearchType.SONG), limit = 5)

        val songs = (result as AppResult.Success).value.songs
        assertEquals(5, songs.size)
        assertEquals("BSTsnWoslP4", songs.first().ref.externalId)
        val search = requests.single { it.path.endsWith("/search") }
        assertTrue(search.body.contains("\"query\":\"Bohemian Rhapsody\""))
        assertTrue(search.body.contains(YouTubeCatalogProvider.SONGS_FILTER))
        assertTrue(search.body.contains("WEB_REMIX"))
    }

    @Test
    fun `returns an empty page without a request when songs are not asked for`() = runTest {
        val result = provider().search("queen", setOf(SearchType.ARTIST, SearchType.ALBUM), limit = 5)

        assertEquals(AppResult.Success(CatalogSearchPage()), result)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `returns an empty page without a request for a blank query`() = runTest {
        val result = provider().search("   ", setOf(SearchType.SONG), limit = 5)

        assertTrue((result as AppResult.Success).value.songs.isEmpty())
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `maps HTTP failures like the shared client does`() = runTest {
        val cases = mapOf(
            HttpStatusCode.TooManyRequests to AppError.Network,
            HttpStatusCode.ServiceUnavailable to AppError.Network,
            HttpStatusCode.NotFound to AppError.NotFound,
            HttpStatusCode.Forbidden to AppError.Unexpected("HTTP 403"),
        )
        cases.forEach { (status, expected) ->
            answer = { respond("", status) }
            val result = provider().search("queen", setOf(SearchType.SONG), limit = 5)
            assertEquals("for $status", AppResult.Failure(expected), result)
        }
    }

    @Test
    fun `reports a transport failure as a network error`() = runTest {
        answer = { throw IOException("offline") }

        val result = provider().search("queen", setOf(SearchType.SONG), limit = 5)

        assertEquals(AppResult.Failure(AppError.Network), result)
    }

    @Test
    fun `reports a malformed response as unexpected`() = runTest {
        answer = { json("this is not json") }

        val result = provider().search("queen", setOf(SearchType.SONG), limit = 5)

        assertTrue((result as AppResult.Failure).error is AppError.Unexpected)
    }

    @Test
    fun `returns plain search suggestions`() = runTest {
        val result = provider().searchSuggestions(" bohem ")

        assertEquals(6, (result as AppResult.Success).value.size)
        assertTrue(requests.single().body.contains("\"input\":\"bohem\""))
    }

    @Test
    fun `declares search suggestions as a capability`() = runTest {
        assertEquals(setOf(CatalogCapability.SEARCH, CatalogCapability.SEARCH_SUGGESTIONS), provider().capabilities)
        assertEquals("youtube", provider().id.value)
    }

    @Test
    fun `health is available when YouTube answers and unavailable when offline`() = runTest {
        assertEquals(ProviderHealth.Available, provider().checkHealth())

        answer = { throw IOException("offline") }
        assertEquals(ProviderHealth.Unavailable("network"), provider().checkHealth())
    }

    @Test
    fun `a playlist is read page after page, each asked for by the one before`() = runTest {
        answer = { request ->
            val next = request.body.toByteArray().decodeToString().contains("PAGE_TWO")
            json(YouTubeFixtures.read(if (next) "browse/playlist_next_page.json" else "browse/playlist_first_page.json"))
        }
        val provider = provider()
        val first = (provider.playlistPage(PLAYLIST, null) as AppResult.Success).value
        val second = (provider.playlistPage(PLAYLIST, first.next) as AppResult.Success).value
        assertEquals(3, second.tracks.size)
        assertTrue(requests[0].body.contains("\"browseId\":\"VL$PLAYLIST\""))
        assertTrue(requests[1].body.contains("\"continuation\":\"PAGE_TWO\""))
        assertEquals(2, requests.size)
    }

    @Test
    fun `a private or missing playlist is not found, and an old token is an error of its own`() = runTest {
        answer = { json(YouTubeFixtures.read("browse/playlist_missing.json")) }
        assertEquals(AppResult.Failure(AppError.NotFound), provider().playlistPage(PLAYLIST, null))
        answer = { respond("", HttpStatusCode.BadRequest) }
        assertEquals(AppResult.Failure(AppError.Unexpected("HTTP 400")), provider().playlistPage(PLAYLIST, "EXPIRED"))
        requests.clear()
        assertEquals(AppResult.Failure(AppError.NotFound), provider().playlistPage("FEmusic_home", null))
        assertTrue("only a playlist's id is asked for", requests.isEmpty())
    }

    private fun MockRequestHandleScope.json(body: String) =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private data class RecordedRequest(val path: String, val body: String)

    private companion object {
        const val PLAYLIST = "PLMC9KNkIncKtPzgY-5rmhvj7fax8fdxoj"
    }
}
