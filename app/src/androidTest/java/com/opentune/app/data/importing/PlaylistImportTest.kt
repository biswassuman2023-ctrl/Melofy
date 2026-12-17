package com.opentune.app.data.importing

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.core.common.result.AppError
import com.opentune.app.data.backup.AndroidChosenFiles
import com.opentune.app.data.backup.LibraryCopy
import com.opentune.app.data.backup.LibraryTransfer
import com.opentune.app.data.library.LibraryTestDatabase
import com.opentune.app.data.library.ok
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.CatalogSearch
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.domain.model.PlaylistImport
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.testing.FakeCatalogRepository
import com.opentune.app.testing.SearchFixtures
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Imports and copies on the real Room and real files; only the music source is the test's own. */
@RunWith(AndroidJUnit4::class)
class PlaylistImportTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val library = LibraryTestDatabase(context)
    private val folder = File(context.cacheDir, "test-import/${UUID.randomUUID()}").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val catalog = FakeCatalogRepository()
    private val files = AndroidChosenFiles(context)
    private val imports = RoomPlaylistImportRepository(
        context, library.store, library.playlists, SongFinder(catalog), files, scope, Dispatchers.IO,
    )

    /** The titles the source has; anything else isn't there. */
    private val there: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var offline = false

    @Before
    fun setUp() {
        catalog.answer = { query -> flow { emit(answer(query)) } }
    }

    @After
    fun tearDown() {
        scope.cancel()
        library.database.close()
        folder.deleteRecursively()
    }

    @Test
    fun aPlaylistIsBroughtInOrderWithWhatIsMissingNamed() = runBlocking {
        there += setOf("Hollow", "Amber")
        assertEquals(FileOutcome.DONE, imports.read(spotify("Late" to listOf("Hollow", "Nowhere", "Amber"), "Other" to listOf("Dune"))))
        assertEquals(listOf("Late", "Other"), all().map { it.name })
        assertTrue("reading a file asks nobody", catalog.searches.isEmpty())
        imports.start(all().first().id)
        val done = untilDone()
        assertEquals(listOf("Nowhere"), done.notFound.map { it.title })
        assertEquals(listOf("Hollow", "Amber"), titles(done.playlist!!))
        assertEquals("the other one was not started", 1, all().last().waiting)

        there += "Nowhere"
        imports.lookAgain(done.id)
        until { all().first().notFound.isEmpty() && all().first().waiting == 0 }
        assertEquals(listOf("Hollow", "Amber", "Nowhere"), titles(done.playlist!!))
        imports.discard(done.id)
        assertEquals(listOf("Other"), all().map { it.name })
        assertEquals("the playlist stays", 3, titles(done.playlist!!).size)
    }

    @Test
    fun withoutAnAnswerItStopsAndGoesOnLaterWhereItWas() = runBlocking {
        there += setOf("Hollow", "Amber")
        imports.read(spotify("Late" to listOf("Hollow", "Amber")))
        offline = true
        imports.start(all().single().id)
        until { imports.work.value.stopped == ImportStop.NO_ANSWER }
        assertEquals("nothing is called missing", 2, all().single().waiting)
        assertNull(all().single().playlist)
        offline = false
        imports.start(all().single().id)
        assertEquals(2, untilDone().added)
        assertNull(imports.work.value.stopped)
    }

    @Test
    fun aDeletedPlaylistIsMadeAgainForTheRest() = runBlocking {
        there += setOf("Hollow", "Amber")
        imports.read(spotify("Late" to listOf("Hollow", "Amber")))
        imports.start(all().single().id)
        until { all().single().added == 1 }
        library.playlists.delete(all().single().playlist!!).ok()
        assertEquals(listOf("Amber"), titles(untilDone().playlist!!))
        assertEquals(1, library.count("playlist"))
    }

    @Test
    fun filesOfAnotherKindChangeNothing() = runBlocking {
        val photo = File(folder, "photo.jpg").apply { writeBytes(ByteArray(100) { it.toByte() }) }
        assertEquals(FileOutcome.NOT_THIS_KIND, imports.read(address(photo)))
        assertEquals(FileOutcome.UNREADABLE, imports.read(address(File(folder, "gone.json"))))
        assertEquals(FileOutcome.UNREADABLE, imports.read("nonsense"))
        assertTrue(all().isEmpty())
    }

    @Test
    fun aCopyOfTheLibraryComesBackOnAnotherPhone() = runBlocking {
        library.favourites.add(library.song("a")).ok()
        val list = library.playlists.create("Late", library.song("b")).ok()
        library.history.record(library.song("c")).ok()
        val file = File(folder, "copy.json").apply { writeText("something longer than the copy".repeat(200)) }
        assertEquals(FileOutcome.DONE, copy(library).saveTo(address(file)))
        assertTrue("never what was only played", "Song c" !in file.readText())

        val other = LibraryTestDatabase(context)
        assertEquals(FileOutcome.DONE, copy(other).bringFrom(address(file)))
        assertEquals(FileOutcome.DONE, copy(other).bringFrom(address(file)))
        assertEquals(listOf(1, 1, 1), listOf("favourite", "playlist", "playlist_song").map(other::count))
        assertEquals("Late", other.playlists.playlist(list).first().ok()!!.playlist.name)
        val spotify = spotify("Late" to listOf("Hollow"))
        assertEquals(FileOutcome.NOT_THIS_KIND, copy(other).bringFrom(spotify))
        file.writeText("{\"format\":99}")
        assertEquals(FileOutcome.NEWER, copy(other).bringFrom(address(file)))
        assertEquals(FileOutcome.UNREADABLE, copy(other).saveTo(address(File(folder, "no/such/folder.json"))))
        other.database.close()
    }

    private fun copy(of: LibraryTestDatabase) = LibraryCopy(LibraryTransfer(of.store), files, Dispatchers.IO)

    private suspend fun answer(query: String): CatalogSearch {
        if (offline) return SearchFixtures.failed(query, AppError.Network)
        val title = query.removeSuffix(" Idris")
        if (title !in there) return SearchFixtures.found(query)
        library.database.songIdentityDao().insert(SongIdentityEntity(title, "test", title))
        return SearchFixtures.found(query, SearchFixtures.song(title, title, "Idris"))
    }

    private fun spotify(vararg playlists: Pair<String, List<String>>): String {
        val text = playlists.joinToString(",", "{\"playlists\":[", "]}") { (name, songs) ->
            songs.joinToString(",", "{\"name\":\"$name\",\"items\":[", "]}") { "{\"track\":{\"trackName\":\"$it\",\"artistName\":\"Idris\",\"albumName\":null}}" }
        }
        return address(File(folder, "Playlist-${UUID.randomUUID()}.json").apply { writeText(text) })
    }

    private fun address(file: File) = android.net.Uri.fromFile(file).toString()

    private suspend fun all(): List<PlaylistImport> = imports.imports.first().ok()

    private suspend fun titles(id: PlaylistId) = library.playlists.playlist(id).first().ok()!!.songs.map { it.title }

    /** The first import, once none of its songs waits. */
    private suspend fun untilDone(): PlaylistImport {
        until { all().first().waiting == 0 && imports.work.value.importing == null }
        return all().first()
    }

    private suspend fun until(condition: suspend () -> Boolean) = withTimeout(20_000) { while (!condition()) delay(30) }
}
