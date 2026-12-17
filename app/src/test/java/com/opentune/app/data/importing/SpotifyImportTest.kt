package com.opentune.app.data.importing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ImportedSong
import com.opentune.app.testing.FakeCatalogRepository
import com.opentune.app.testing.SearchFixtures.failed
import com.opentune.app.testing.SearchFixtures.found
import com.opentune.app.testing.SearchFixtures.noSources
import com.opentune.app.testing.SearchFixtures.other
import com.opentune.app.testing.SearchFixtures.song
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The shape of Spotify's files, with made-up songs. */
class SpotifyImportTest {

    private val catalog = FakeCatalogRepository()
    private val finder = SongFinder(catalog)

    @Test
    fun `playlists are read with their songs, and what isn't a song is passed over`() {
        val file = """
            {"playlists":[
              {"name":" Night Drive ","lastModifiedDate":"2026-01-02","items":[
                {"track":{"trackName":"Hollow","artistName":"Idris","albumName":"Rooms","trackUri":"spotify:track:1"},"episode":null,"localTrack":null},
                {"track":{"trackName":"Hollow","artistName":"Idris","albumName":"Rooms (Deluxe)"}},
                {"track":null,"episode":{"episodeName":"A podcast"}},
                {"track":{"trackName":"","artistName":"Nobody"}},
                {"track":{"trackName":"Amber","artistName":"Mere","albumName":""}}
              ]},
              {"name":"Empty","items":[]},
              {"name":"   ","items":[{"track":{"trackName":"X","artistName":"Y"}}]},
              "nonsense"
            ]}
        """
        val playlist = readSpotifyFile(file, "Liked songs")!!.single()
        assertEquals("Night Drive", playlist.name)
        assertEquals(listOf(ImportedSong("Hollow", "Idris", "Rooms"), ImportedSong("Amber", "Mere")), playlist.songs)
    }

    @Test
    fun `liked songs are a playlist of their own`() {
        val file = """{"tracks":[{"artist":"Idris","album":"Rooms","track":"Hollow","uri":"spotify:track:1"}],"albums":[]}"""
        assertEquals(listOf(FoundPlaylist("Liked songs", listOf(ImportedSong("Hollow", "Idris", "Rooms")))), readSpotifyFile(file, "Liked songs"))
    }

    @Test
    fun `another file is not taken for one of Spotify's`() {
        listOf("", "not json", "[]", "42", "{}", """{"format":1,"songs":[]}""", """{"playlists":"none"}""", "{\"playlists\":[").forEach {
            assertNull(it, readSpotifyFile(it, "Liked songs"))
        }
    }

    @Test
    fun `only the same song by the same artist is taken, never another version`() = runTest {
        val live = song("live", "Hollow (Live)", "Idris")
        val cover = song("cover", "Hollow", "Somebody Else")
        val right = song("right", "Hollow", "Idris")
        catalog.answer = { flowOf(found(it, live, cover, right)) }
        assertEquals(Finding.Found(right), finder.find(ImportedSong("Hollow", "Idris")))
        assertEquals(listOf("Hollow Idris"), catalog.searches)
        catalog.answer = { flowOf(found(it, live, cover)) }
        assertEquals(Finding.NotThere, finder.find(ImportedSong("Hollow", "Idris")))
    }

    @Test
    fun `the version on the named album is preferred, and a missing length is no obstacle`() = runTest {
        val single = song("single", "Hollow", "Idris").copy(duration = null, album = AlbumCredit("Hollow"))
        val album = song("album", "Hollow", "Idris").copy(duration = null, album = AlbumCredit("Rooms"))
        catalog.answer = { flowOf(found(it, single, album)) }
        assertEquals(Finding.Found(album), finder.find(ImportedSong("Hollow", "Idris", "Rooms")))
    }

    @Test
    fun `a song isn't called missing when nobody answered`() = runTest {
        val wanted = ImportedSong("Hollow", "Idris")
        catalog.answer = { flowOf(failed(it, AppError.Network)) }
        assertEquals(Finding.NoAnswer, finder.find(wanted))
        catalog.answer = { flowOf(noSources(it)) }
        assertEquals(Finding.NoSource, finder.find(wanted))
        catalog.answer = { flowOf(found(it, failed = listOf(other))) }
        assertEquals("one source answered", Finding.NotThere, finder.find(wanted))
    }
}
