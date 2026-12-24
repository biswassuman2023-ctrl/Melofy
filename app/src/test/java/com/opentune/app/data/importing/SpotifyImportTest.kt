package com.opentune.app.data.importing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.FileSongState
import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.testing.FakeCatalogRepository
import com.opentune.app.testing.SearchFixtures.failed
import com.opentune.app.testing.SearchFixtures.found
import com.opentune.app.testing.SearchFixtures.noSources
import com.opentune.app.testing.SearchFixtures.other
import com.opentune.app.testing.SearchFixtures.song
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The shape of Spotify's files, with made-up songs. */
class SpotifyImportTest {

    private val catalog = FakeCatalogRepository()
    private val finder = SongFinder(catalog)

    private val file = """
        {"playlists":[
          {"name":" Night Drive ","lastModifiedDate":"2026-01-02","collaborators":[],"items":[
            {"track":{"trackName":"Hollow","artistName":"Idris","albumName":"Rooms","trackUri":"spotify:track:1"},"episode":null,"audiobook":null,"localTrack":null,"addedDate":"2026-01-01"},
            {"track":{"trackName":"Hollow","artistName":"Idris","albumName":"Rooms (Deluxe)"}},
            {"track":null,"episode":{"episodeName":"Tides, part 1","showName":"Harbour Talk"}},
            {"track":null,"audiobook":{"audiobookName":"The Long Shore","chapterName":"Chapter 2"}},
            {"track":null,"localTrack":{"uri":"spotify:local:Mere:Home+Tapes:Kitchen+Song+%28Demo%29:215"}},
            {"track":null,"localTrack":{"uri":"spotify:local::::0"}},
            {"track":{"trackName":"","artistName":"Nobody"}},
            {"track":{"trackName":"Amber","artistName":"","albumName":""}},
            {"track":{"trackName":"Hollow","artistName":"Idris","albumName":"Rooms"}},
            "nonsense"
          ],"description":null,"numberOfFollowers":0},
          {"name":"Empty","items":[]},
          {"name":"   ","items":[{"track":{"trackName":"X","artistName":"Y"}}]},
          "nonsense"
        ]}
    """

    @Test
    fun `everything a playlist lists is kept in order, and said to be what it is`() {
        val playlist = readSpotifyJson(file, "Liked songs")!!.single()
        assertEquals("Night Drive", playlist.name)
        assertEquals(
            listOf(
                SpotifyEntry("Hollow", "Idris", "Rooms"),
                SpotifyEntry("Hollow", "Idris", "Rooms (Deluxe)"),
                SpotifyEntry("Tides, part 1", "Harbour Talk", null, FileSongState.EPISODE),
                SpotifyEntry("Chapter 2", "The Long Shore", null, FileSongState.EPISODE),
                SpotifyEntry("Kitchen Song (Demo)", "Mere", "Home Tapes", FileSongState.LOCAL, seconds = 215),
                SpotifyEntry("", null, null, FileSongState.UNNAMED),
                SpotifyEntry("", "Nobody", null, FileSongState.UNNAMED),
                SpotifyEntry("Amber", null, null),
                SpotifyEntry("Hollow", "Idris", "Rooms", FileSongState.REPEAT),
            ),
            playlist.entries,
        )
    }

    @Test
    fun `liked songs are a playlist too, and other files are refused`() {
        val liked = readSpotifyJson("""{"tracks":[{"artist":"Mere","album":"Low","track":"Amber","uri":"spotify:track:2"}],"albums":[]}""", "Liked songs")!!.single()
        assertEquals("Liked songs" to listOf(SpotifyEntry("Amber", "Mere", "Low")), liked.name to liked.entries)
        listOf("", "not json", "[]", "{}", """{"playlists":7}""", """[{"ts":"2026","master_metadata_track_name":"X"}]""").forEach {
            assertNull(it, readSpotifyJson(it, "Liked songs"))
        }
        assertEquals("a mark some editors put first", 1, readSpotifyJson("\uFEFF$file", "")!!.size)
    }

    @Test
    fun `the whole ZIP can be chosen, and only its playlist files are read`() {
        val second = """{"playlists":[{"name":"Late","items":[{"track":{"trackName":"Dune","artistName":"Idris"}}]}]}"""
        val zip = zip(
            "Spotify Account Data/ReadMeFirst.pdf" to "no",
            "Spotify Account Data/Playlist1.json" to file,
            "Spotify Account Data/StreamingHistory_music_0.json" to """{"playlists":[{"name":"Never","items":[{"track":{"trackName":"X","artistName":"Y"}}]}]}""",
            "Spotify Account Data/Playlist2.json" to second,
            "Spotify Account Data/YourLibrary.json" to """{"tracks":[{"artist":"Mere","album":"Low","track":"Amber"}]}""",
        )
        assertEquals(listOf("Night Drive", "Late", "Liked songs"), readSpotifyFile(zip, "Liked songs")!!.map { it.name })
        assertNull("a ZIP of something else", readSpotifyFile(zip("photo.jpg" to "x"), ""))
        assertNull("a ZIP cut off at its start", readSpotifyFile(zip.copyOf(40), ""))
        assertEquals("one that is not packed reads the same", 1, readSpotifyFile(file.encodeToByteArray(), "")!!.size)
    }

    @Test
    fun `a ZIP that unpacks to far more than it says is given up`() {
        val bomb = zip("Playlist1.json" to " ".repeat(17 * 1024 * 1024))
        assertNull(readSpotifyFile(bomb, ""))
    }

    @Test
    fun `the same playlist has the same fingerprint, and a changed one another`() {
        fun print(text: String) = readSpotifyJson(text, "")!!.single().fingerprint()
        assertEquals(print(file), print(file))
        assertNotEquals(print(file), print(file.replace("Amber", "Ember")))
        assertNotEquals(print(file), print(file.replace("Night Drive", "Night Ride")))
    }

    @Test
    fun `one certain recording is taken, and the others that came up are kept`() = runTest {
        val live = song("live", "Hollow (Live)", "Idris")
        val cover = song("cover", "Hollow", "Somebody Else")
        val right = song("right", "Hollow", "Idris")
        catalog.answer = { flowOf(found(it, live, cover, right)) }
        val finding = finder.find(WantedSong("Hollow", "Idris")) as Finding.Found
        assertEquals("right", finding.song.ref.externalId)
        assertEquals(listOf("live"), finding.others.map { it.ref.externalId })
        assertEquals(listOf("Hollow Idris"), catalog.searches)
        catalog.answer = { flowOf(found(it, cover)) }
        assertEquals(Finding.NotThere, finder.find(WantedSong("Hollow", "Idris")))
    }

    @Test
    fun `another version is never taken by itself, but offered`() {
        val wanted = WantedSong("Hollow", "Idris", "Rooms")
        listOf("Hollow (Live at the Pier)", "Hollow - Night Remix", "Hollow (Remastered 2011)", "Hollow (Acoustic)", "Hollow (Clean)", "Hollow (Sped Up)").forEach {
            assertEquals(it, listOf(it), unsure(wanted, song("a", it, "Idris")))
        }
        assertEquals("nor the plain one for a remaster", listOf("Hollow"), unsure(WantedSong("Hollow - Remastered 2011", "Idris"), song("a", "Hollow", "Idris")))
        assertEquals(listOf("Hollow"), unsure(WantedSong("Hollow - Live", "Idris"), song("a", "Hollow", "Idris")))
        assertEquals("right", (finder.judge(WantedSong("Hollow - Live", "Idris"), listOf(song("a", "Hollow", "Idris"), song("right", "Hollow (Live)", "Idris"))) as Finding.Found).song.ref.externalId)
    }

    @Test
    fun `recordings that differ in length or in being explicit are the user's to choose`() {
        val wanted = WantedSong("Hollow", "Idris")
        val short = song("short", "Hollow", "Idris").copy(duration = 200.seconds)
        val long = song("long", "Hollow", "Idris").copy(duration = 320.seconds)
        assertEquals(2, unsure(wanted, short, long)?.size)
        assertEquals(2, unsure(wanted, short, short.copy(refs = long.refs, explicit = true))?.size)
        val same = short.copy(refs = long.refs, duration = 202.seconds)
        assertEquals("short", (finder.judge(wanted, listOf(short, same)) as Finding.Found).song.ref.externalId)
    }

    @Test
    fun `the album decides between two lengths, and a missing length is no obstacle`() {
        fun on(id: String, album: String, length: Duration?) = song(id, "Hollow", "Idris").copy(duration = length, album = AlbumCredit(album))
        val finding = finder.judge(WantedSong("Hollow", "Idris", "Rooms"), listOf(on("single", "Hollow", 180.seconds), on("album", "Rooms", 240.seconds)))
        assertEquals("album", (finding as Finding.Found).song.ref.externalId)
        assertEquals("single", finding.others.single().ref.externalId)
        assertEquals("x", (finder.judge(WantedSong("Hollow", "Idris", "Rooms"), listOf(on("x", "Rooms", null))) as Finding.Found).song.ref.externalId)
    }

    @Test
    fun `a title with a version in it is asked for bare too when nothing fits`() = runTest {
        val studio = song("studio", "Hollow", "Idris")
        catalog.answer = { flowOf(if (it == "Hollow Idris") found(it, studio) else found(it, song("x", "Another (Live)", "Idris"))) }
        val finding = finder.find(WantedSong("Hollow - Live On The Pier, 1994", "Idris"))
        assertEquals("the studio one is only offered", listOf("Hollow"), (finding as Finding.Unsure).choices.map { it.title })
        assertEquals(listOf("Hollow - Live On The Pier, 1994 Idris", "Hollow Idris"), catalog.searches)
        finder.find(WantedSong("Hollow (Remix) [2020]", "Idris"))
        assertEquals("Hollow Idris", catalog.searches.last())
        val before = catalog.searches.size
        finder.find(WantedSong("(No) Tomorrow", "Idris"))
        finder.find(WantedSong("Elsewhere", "Idris"))
        assertEquals("asked once each", before + 2, catalog.searches.size)
    }

    @Test
    fun `without an artist nothing is certain`() {
        assertEquals(listOf("Hollow"), unsure(WantedSong("Hollow", null), song("a", "Hollow", "Idris"), song("b", "Something Else", "Idris")))
    }

    @Test
    fun `a song isn't called missing when nobody answered`() = runTest {
        val wanted = WantedSong("Hollow", "Idris")
        catalog.answer = { flowOf(failed(it, AppError.Network)) }
        assertEquals(Finding.NoAnswer, finder.find(wanted))
        catalog.answer = { flowOf(noSources(it)) }
        assertEquals(Finding.NoSource, finder.find(wanted))
        catalog.answer = { flowOf(found(it, failed = listOf(other))) }
        assertEquals("one source answered", Finding.NotThere, finder.find(wanted))
    }

    @Test
    fun `what was found is written and read again, and what can't be read is nothing`() {
        val songs = listOf(
            FoundSong(ProviderRef(ProviderId("youtube"), "a/b"), "Hollow \"x\"", "Idris", "Rooms", "https://c", 200.seconds, explicit = true),
            FoundSong(ProviderRef(ProviderId("test"), "2"), "Amber", null),
        )
        assertEquals(songs, songs.toKept().toFound())
        assertNull(emptyList<FoundSong>().toKept())
        listOf(null, "", "{}", """[{"p":"Not An Id","i":"1","t":"x"}]""").forEach { assertEquals(it, emptyList<FoundSong>(), it.toFound()) }
    }

    /** The titles offered, or null when it wasn't unsure. */
    private fun unsure(wanted: WantedSong, vararg songs: Song): List<String>? =
        (finder.judge(wanted, songs.toList()) as? Finding.Unsure)?.choices?.map { it.title }

    private fun zip(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            files.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.encodeToByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray()
}
