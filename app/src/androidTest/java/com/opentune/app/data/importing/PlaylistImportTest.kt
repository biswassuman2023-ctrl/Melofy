package com.opentune.app.data.importing

import kotlinx.coroutines.flow.MutableStateFlow
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.domain.repository.ProviderSettingsRepository
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.PlaylistChoice
import com.opentune.app.domain.model.PlaylistCheck
import com.opentune.app.domain.model.CannotCheck
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.core.common.result.AppError
import com.opentune.app.data.backup.AndroidChosenFiles
import com.opentune.app.data.backup.LibraryCopy
import com.opentune.app.data.backup.LibraryTransfer
import com.opentune.app.data.library.LibraryTestDatabase
import com.opentune.app.data.library.ok
import com.opentune.app.data.repository.RoomSongIdentityRepository
import com.opentune.app.domain.model.CatalogSearch
import com.opentune.app.domain.model.FileFilter
import com.opentune.app.domain.model.FileImport
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.FileSongState
import com.opentune.app.domain.model.FileStage
import com.opentune.app.domain.model.FileTrack
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.testing.FakeCatalogRepository
import com.opentune.app.testing.SearchFixtures
import com.opentune.app.testing.SpotifyExport
import com.opentune.app.testing.SpotifyExport.track
import java.io.File
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Playlists from Spotify's file on the real Room and real files; only the music source is the test's own. */
@RunWith(AndroidJUnit4::class)
class PlaylistImportTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val library = LibraryTestDatabase(context)
    private val folder = File(context.cacheDir, "test-import/${UUID.randomUUID()}").apply { mkdirs() }
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val catalog = FakeCatalogRepository()
    private val files = AndroidChosenFiles(context)
    private var imports = repository()

    /** Titles the source doesn't have, and ones it only has live. Anything else is there. */
    private val gone = mutableSetOf<String>()
    private val live = mutableSetOf<String>()
    @Volatile private var offline = false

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
    fun aPlaylistIsLookedForThenBroughtAtOnceAndInOrder() = runBlocking {
        gone += "Nowhere"
        live += "Harbour"
        val read = imports.read(listOf(spotify("Late" to listOf(track("Hollow"), track("Nowhere"), SpotifyExport.EPISODE, track("Harbour"), SpotifyExport.LOCAL, track("Amber"), track("Hollow")), "Other" to listOf(track("Dune")))))
        assertEquals(FileOutcome.DONE, read.outcome)
        assertEquals(listOf("Late", "Other"), all().map { it.name })
        assertEquals(read.imports, all().map { it.id })
        assertTrue("reading a file asks nobody", catalog.searches.isEmpty())
        val id = read.imports.first()
        look(id)
        val songs = find(id).songs
        assertEquals(listOf(7, 0, 2, 2, 1, 1, 1, 1, 1), songs.run { listOf(total, waiting, matched, ready, toCheck, notFound, local, episodes, repeats) })
        assertEquals("the other one was not looked for", FileStage.READ, all().last().stage)
        assertEquals("nothing is in the library yet", 0, library.count("playlist"))

        // The user says that the live one will do.
        val harbour = tracks(id, FileFilter.CHECK).single()
        assertEquals("Harbour (Live)", harbour.choices.single().title)
        imports.choose(id, harbour.position, harbour.choices.single())
        save(id)
        assertEquals(listOf("Hollow", "Harbour (Live)", "Amber"), titles(find(id).playlist!!))
        assertEquals(listOf("Nowhere", "Tides, part 1", "Kitchen Song"), tracks(id, FileFilter.NOT_ADDED).map { it.title })
        imports.discard(id)
        assertEquals(listOf("Other"), all().map { it.name })
        assertEquals("the playlist stays", 1, library.count("playlist"))
    }

    @Test
    fun onlyTickedSongsAreLookedForAndBrought() = runBlocking {
        val id = read(listOf(track("Hollow"), track("Amber"), track("Dune")))
        imports.pickAll(id, false)
        imports.pick(id, 2, true)
        look(id)
        assertEquals(listOf("Dune Idris"), catalog.searches)
        imports.pick(id, 0, true)
        look(id)
        imports.pick(id, 2, false)
        save(id)
        assertEquals(listOf("Hollow"), titles(find(id).playlist!!))
        assertEquals(2, find(id).songs.leftOut)
    }

    @Test
    fun aSongCanBeChosenByHandAndChosenAgain() = runBlocking {
        gone += "Nowhere"
        val id = read(listOf(track("Nowhere"), SpotifyExport.LOCAL, SpotifyExport.EPISODE))
        look(id)
        val hollow = imports.search("Hollow Idris").songs.single()
        val dune = imports.search("Dune Idris").songs.single()
        imports.choose(id, 0, hollow)
        imports.choose(id, 0, dune)
        val changed = tracks(id).first()
        assertEquals("Dune" to listOf("Hollow"), changed.match?.title to changed.choices.map { it.title })
        assertEquals("Spotify's own words stay", "Nowhere", changed.title)
        imports.choose(id, 1, hollow)
        imports.choose(id, 2, hollow)
        assertEquals("a podcast never becomes a song", FileSongState.EPISODE, tracks(id)[2].state)
        imports.lookAgain(id)
        settled()
        assertEquals("what the user chose isn't looked for again", "Dune", tracks(id).first().match?.title)
        save(id)
        assertEquals(listOf("Dune", "Hollow"), titles(find(id).playlist!!))
        offline = true
        assertEquals(ImportStop.NO_ANSWER, imports.search("Hollow").problem)
    }

    @Test
    fun withoutAnAnswerItStopsAndGoesOnLaterWhereItWas() = runBlocking {
        val id = read(listOf(track("Hollow"), track("Amber")))
        offline = true
        imports.look(id)
        until { imports.work.value.problem == ImportStop.NO_ANSWER }
        assertEquals("asked twice before giving up", 2, catalog.searches.size)
        assertEquals("nothing is called missing", 2, find(id).songs.waiting)
        offline = false
        look(id)
        assertEquals(2, find(id).songs.ready)
        assertNull(imports.work.value.problem)
    }

    @Test
    fun whatWasFoundOutlivesMelofyBeingClosed() = runBlocking {
        val id = read(List(101) { track("Song $it") })
        imports.pause = 5.seconds
        imports.look(id)
        until { find(id).songs.matched == 1 }
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        imports = repository()
        assertEquals("it doesn't start by itself", null, imports.work.value.task)
        assertEquals(FileStage.LOOKING to 100, find(id).run { stage to songs.waiting })
        look(id)
        save(id)
        assertEquals(List(101) { "Song $it" }, titles(find(id).playlist!!))
        assertEquals("the first one wasn't asked for again", 101, catalog.searches.size)
    }

    @Test
    fun longPlaylistsKeepTheirOrderAndAreShownInParts() = runBlocking {
        listOf(100, 3_000).forEach { count ->
            val id = read(List(count) { track("Song $it") }, name = "Long $count")
            assertEquals(100, tracks(id).size)
            look(id)
            save(id)
            assertEquals(List(count) { "Song $it" }, titles(find(id).playlist!!))
        }
    }

    @Test
    fun aFileReadAgainKeepsWhatWasDoneAndMakesRoomForTheNext() = runBlocking {
        val first = read(listOf(track("Hollow")))
        assertEquals("not here twice", first, read(listOf(track("Hollow"))))
        val second = read(listOf(track("Amber")))
        assertEquals("one nobody touched makes room", listOf(second), all().map { it.id })
        look(second)
        read(listOf(track("Dune")))
        assertTrue("one that was looked for stays", all().any { it.id == second })
        save(second)
        val again = read(listOf(track("Amber")))
        assertEquals("Late", find(again).earlier)
        library.playlists.delete(find(second).playlist!!).ok()
        assertNull(find(again).earlier)
        assertNull(find(second).playlist)
    }

    @Test
    fun twoEntriesThatAreOneSongHereAreBroughtOnce() = runBlocking {
        val id = read(listOf(track("Hollow", album = "Rooms"), track("Hollow", album = "Best Of")))
        look(id)
        assertEquals(2 to 1, find(id).songs.run { matched to ready })
        save(id)
        assertEquals(listOf("Hollow"), titles(find(id).playlist!!))
    }

    @Test
    fun aZipAndSeveralFilesAreReadAndOthersChangeNothing() = runBlocking {
        val one = SpotifyExport.json(SpotifyExport.playlist("One", listOf(track("Hollow"))))
        val two = SpotifyExport.json(SpotifyExport.playlist("Two", listOf(track("Amber"))))
        val zip = SpotifyExport.zip(folder, "Playlist1.json" to one, "ReadMe.txt" to "x", "Playlist2.json" to two, "YourLibrary.json" to "{\"tracks\":[{\"artist\":\"Mere\",\"track\":\"Low\"}]}")
        assertEquals(3, imports.read(listOf(zip)).imports.size)
        assertEquals(listOf("One", "Two", "Liked songs"), all().map { it.name })
        val photo = SpotifyExport.address(File(folder, "photo.jpg").apply { writeBytes(ByteArray(100) { it.toByte() }) })
        val mixed = imports.read(listOf(photo, SpotifyExport.save(folder, "Playlist1.json", one)))
        assertEquals(1 to 1, mixed.imports.size to mixed.skipped)
        val before = all()
        assertEquals(FileOutcome.NOT_THIS_KIND, imports.read(listOf(photo)).outcome)
        assertEquals(FileOutcome.UNREADABLE, imports.read(listOf(SpotifyExport.address(File(folder, "gone.json")))).outcome)
        assertEquals(FileOutcome.UNREADABLE, imports.read(listOf("nonsense")).outcome)
        assertEquals(before, all())
        assertTrue("the file is only read", File(folder, "my_spotify_data.zip").exists())
        assertEquals("and never copied", listOf("my_spotify_data.zip"), context.filesDir.walk().plus(context.cacheDir.walk()).filter { it.name.endsWith(".zip") }.map { it.name }.toList())
    }

    @Test
    fun aCopyOfTheLibraryComesBackOnAnotherPhone() = runBlocking {
        library.favourites.add(library.song("a")).ok()
        val list = library.playlists.create("Late", library.song("b")).ok()
        library.history.record(library.song("c")).ok()
        val file = File(folder, "copy.json").apply { writeText("something longer than the copy".repeat(200)) }
        assertEquals(FileOutcome.DONE, copy(library).saveTo(SpotifyExport.address(file)))
        assertTrue("never what was only played", "Song c" !in file.readText())

        val other = LibraryTestDatabase(context)
        assertEquals(FileOutcome.DONE, copy(other).bringFrom(SpotifyExport.address(file)))
        assertEquals(FileOutcome.DONE, copy(other).bringFrom(SpotifyExport.address(file)))
        assertEquals(listOf(1, 1, 1), listOf("favourite", "playlist", "playlist_song").map(other::count))
        assertEquals("Late", other.playlists.playlist(list).first().ok()!!.playlist.name)
        val spotify = spotify("Late" to listOf(track("Hollow")))
        assertEquals(FileOutcome.NOT_THIS_KIND, copy(other).bringFrom(spotify))
        file.writeText("{\"format\":99}")
        assertEquals(FileOutcome.NEWER, copy(other).bringFrom(SpotifyExport.address(file)))
        assertEquals(FileOutcome.UNREADABLE, copy(other).saveTo(SpotifyExport.address(File(folder, "no/such/folder.json"))))
        other.database.close()
    }

    @Test
    fun aNewerFileShowsWhatChangedAndUpdatesTheSamePlaylist() = runBlocking {
        val first = read(listOf(track("Hollow"), track("Amber"), track("Dune")))
        look(first)
        save(first)
        val id = find(first).playlist!!
        val refresh = RoomPlaylistRefreshRepository(
            library.store, ProviderRegistry(emptySet(), NoSettings), RoomSongIdentityRepository(library.database.songIdentityDao()), scope, Dispatchers.IO,
        )
        assertEquals(PlaylistCheck.Cannot(CannotCheck.NEEDS_NEWER_FILE), refresh.check(id))

        catalog.searches.clear()
        gone += "Nowhere"
        val second = read(listOf(track("Amber"), track("Hollow"), track("Birch"), track("Nowhere")))
        assertEquals(PlaylistCheck.Cannot(CannotCheck.NEW_FILE_WAITS), refresh.check(id))
        look(second)
        assertTrue("songs found before aren't looked for again: ${catalog.searches}", catalog.searches.none { "Hollow" in it || "Amber" in it })
        val changes = (refresh.check(id) as PlaylistCheck.Found).changes
        assertEquals(listOf("Birch"), changes.added.map { it.title })
        assertEquals(listOf("Dune"), changes.gone.map { it.title })
        assertTrue(changes.reordered)
        refresh.apply(changes.token, PlaylistChoice(add = true, remove = false, reorder = false)).ok()
        assertEquals(listOf("Hollow", "Birch", "Amber", "Dune"), titles(id))
        assertEquals("no second playlist", 1, library.count("playlist"))
        assertEquals("the newer file is what it is compared with now", listOf(second to id), all().map { it.id to it.playlist })
        assertEquals(PlaylistCheck.Cannot(CannotCheck.NEEDS_NEWER_FILE), refresh.check(id))
    }

    private object NoSettings : ProviderSettingsRepository {
        override val settings = MutableStateFlow<Map<ProviderId, ProviderSetting>>(emptyMap())
        override suspend fun save(id: ProviderId, setting: ProviderSetting) = Unit
    }

    private fun copy(of: LibraryTestDatabase) = LibraryCopy(LibraryTransfer(of.store), files, Dispatchers.IO)

    private fun repository() = RoomPlaylistImportRepository(
        context, library.store, RoomSongIdentityRepository(library.database.songIdentityDao()), SongFinder(catalog), files, scope, Dispatchers.IO,
    ).also { it.pause = Duration.ZERO }

    private fun answer(query: String): CatalogSearch {
        if (offline) return SearchFixtures.failed(query, AppError.Network)
        val title = query.removeSuffix(" Idris")
        if (title in gone) return SearchFixtures.found(query)
        val found = if (title in live) "$title (Live)" else title
        return SearchFixtures.found(query, SearchFixtures.song(title, found, "Idris"))
    }

    private fun spotify(vararg playlists: Pair<String, List<String>>): String =
        SpotifyExport.save(folder, "Playlist-${UUID.randomUUID()}.json", SpotifyExport.json(*playlists.map { SpotifyExport.playlist(it.first, it.second) }.toTypedArray()))

    private suspend fun read(items: List<String>, name: String = "Late"): String = imports.read(listOf(spotify(name to items))).imports.single()

    private suspend fun all(): List<FileImport> = imports.imports.first().ok()

    private suspend fun find(id: String): FileImport = checkNotNull(all().firstOrNull { it.id == id })

    private suspend fun tracks(id: String, filter: FileFilter = FileFilter.ALL): List<FileTrack> = imports.tracks(id, filter, 100).first()

    private suspend fun titles(id: PlaylistId) = library.playlists.playlist(id).first().ok()!!.songs.map { it.title }

    /** Looks for every ticked song, to the end. */
    private suspend fun look(id: String) {
        imports.look(id)
        until { find(id).songs.waiting == 0 }
        settled()
    }

    private suspend fun save(id: String) {
        imports.save(id)
        until { find(id).stage == FileStage.DONE }
        settled()
        assertNotNull(find(id).playlist)
    }

    private suspend fun settled() = until { imports.work.value.task == null }

    private suspend fun until(condition: suspend () -> Boolean) = withTimeout(60_000) { while (!condition()) delay(30) }
}
