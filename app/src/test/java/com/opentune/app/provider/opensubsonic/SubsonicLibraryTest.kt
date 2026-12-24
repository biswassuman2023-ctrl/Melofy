package com.opentune.app.provider.opensubsonic

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import com.opentune.app.domain.model.AlbumOrder
import com.opentune.app.domain.model.ServerFolder
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.Url
import java.io.File
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Looking through a server: what is asked, and what becomes of answers with holes in them. */
@OptIn(ExperimentalCoroutinesApi::class)
class SubsonicLibraryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val asked = ArrayList<Url>()
    private var answer = """{"status":"ok"}"""
    private var offline = false
    private val http = createHttpClient(
        MockEngine { request ->
            asked += request.url
            if (offline) throw IOException("gone")
            respond("""{"subsonic-response":$answer}""")
        },
        networkJson(),
    )
    private val accounts by lazy { ServerAccounts(File(folder.root, "account"), FlippingBox(), UnconfinedTestDispatcher()) }
    private val account = ServerAccount("https://music.test", "sam", "sesame")
    private val library by lazy { SubsonicLibrary(accounts, SubsonicClient(http, networkJson())) }

    private fun <T> AppResult<T>.good() = (this as AppResult.Success).value
    private fun <T> AppResult<T>.error() = (this as AppResult.Failure).error
    private fun asked(name: String) = asked.last().parameters[name]
    private fun method() = asked.last().rawSegments.last()

    @Test
    fun `albums are asked for in parts, in an order and from one library`() = runTest {
        accounts.save(account)
        answer = """{"status":"ok","albumList2":{"album":[{"id":"al-1","name":"Rooms","artist":"Idris","coverArt":"al-1","year":2019,"songCount":9},{"id":"al-2","year":0,"songCount":0},{"name":"no id"}]}}"""
        val albums = library.albums("3", AlbumOrder.NEWEST, offset = 200, count = 100).good()
        assertEquals("getAlbumList2.view", method())
        assertEquals(listOf("newest", "200", "100", "3"), listOf("type", "offset", "size", "musicFolderId").map(::asked))
        assertEquals(listOf("${account.key}/al-1", "${account.key}/al-2"), albums.map { it.id })
        assertEquals(listOf("Rooms", "Idris", 2019, 9), albums[0].run { listOf(title, artist, year, songCount) })
        assertEquals("a cover never holds the sign-in", ServerCover(account.key, "al-1").toUrl(), albums[0].artwork?.url)
        assertEquals("what isn't said stays unknown", listOf(null, null, null, null, null), albums[1].run { listOf(title, artist, year, songCount, artwork) })
        library.albums(null, AlbumOrder.NAME, 0, 50)
        assertEquals("alphabeticalByName", asked("type"))
        assertNull("every library", asked("musicFolderId"))
        library.albums(null, AlbumOrder.ARTIST, 0, 50)
        assertEquals("alphabeticalByArtist", asked("type"))
    }

    @Test
    fun `libraries, artists, an artist and an album are read`() = runTest {
        accounts.save(account)
        answer = """{"status":"ok","musicFolders":{"musicFolder":[{"id":0,"name":"Music"},{"id":"b"},{"name":"no id"}]}}"""
        assertEquals(listOf(ServerFolder("0", "Music"), ServerFolder("b", "b")), library.folders().good())
        answer = """{"status":"ok","artists":{"ignoredArticles":"The","index":[{"name":"A","artist":[{"id":"1","name":"Abel","albumCount":2}]},{"name":"#","artist":[{"id":"2"}]},{"name":"B"}]}}"""
        val artists = library.artists(null).good()
        assertEquals(listOf("Abel" to 2, null to null), artists.map { it.name to it.albumCount })
        answer = """{"status":"ok","artist":{"id":"1","name":"Abel","album":[{"id":"al-1","name":"Rooms"}]}}"""
        val artist = library.artist(artists[0].id).good()
        assertEquals("1", asked("id"))
        assertEquals("Abel" to listOf("Rooms"), artist.artist.name to artist.albums.map { it.title })
        answer = """{"status":"ok","album":{"id":"al-1","name":"Rooms","song":[{"id":"9","title":"Hollow"},{"id":"10","title":"A film","isVideo":true},{"id":"11"}]}}"""
        val album = library.album(artist.albums[0].id).good()
        assertEquals("getAlbum.view", method())
        assertEquals("only what can be played and named", listOf("Hollow"), album.second.map { it.title })
        assertEquals("${account.key}/9", album.second[0].ref.externalId)
    }

    @Test
    fun `all songs are a search for nothing, in parts`() = runTest {
        accounts.save(account)
        answer = """{"status":"ok","searchResult3":{"song":[{"id":"9","title":"Hollow"}]}}"""
        assertEquals(1, library.songs(null, offset = 300, count = 100).good().size)
        assertEquals(listOf("", "300", "100", "0"), listOf("query", "songOffset", "songCount", "albumCount").map(::asked))
        answer = """{"status":"ok"}"""
        assertEquals("an older server may say nothing", 0, library.songs(null, 0, 100).good().size)
    }

    @Test
    fun `another server's page is never asked for, and faults are told apart`() = runTest {
        assertEquals("nobody connected", AppError.NotFound, library.folders().error())
        accounts.save(account)
        assertEquals(AppError.NotFound, library.album("other/al-1").error())
        assertEquals(0, asked.size)
        answer = """{"status":"failed","error":{"code":70}}"""
        assertEquals(AppError.NotFound, library.album("${account.key}/al-1").error())
        answer = """{"status":"ok"}"""
        assertEquals("an answer without the album", AppError.NotFound, library.album("${account.key}/al-1").error())
        offline = true
        assertEquals(AppError.Network, library.artists(null).error())
    }
}
