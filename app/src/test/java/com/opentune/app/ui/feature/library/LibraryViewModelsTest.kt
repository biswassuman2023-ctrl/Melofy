package com.opentune.app.ui.feature.library

import androidx.lifecycle.SavedStateHandle
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadProgress
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.SongDownload
import com.opentune.app.domain.model.SongId
import com.opentune.app.testing.FakeDownloads
import com.opentune.app.testing.FakeLibraryRestore
import com.opentune.app.testing.FakePlaylistRefresh
import com.opentune.app.testing.FakeServerLibrary
import com.opentune.app.testing.InMemoryFavourites
import com.opentune.app.testing.InMemoryLibraryView
import com.opentune.app.testing.InMemoryPlayHistory
import com.opentune.app.testing.InMemoryPlaylists
import com.opentune.app.testing.SearchFixtures.glasshouse
import com.opentune.app.testing.SearchFixtures.hollow
import com.opentune.app.testing.SearchFixtures.nightBus
import com.opentune.app.testing.SearchFixtures.song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val favourites = InMemoryFavourites(nightBus, hollow)
    private val playlists = InMemoryPlaylists("Late" to listOf(nightBus))
    private val history = InMemoryPlayHistory(*(1..9).map { song("$it", "Song $it") }.toTypedArray())
    private val restore = FakeLibraryRestore()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the library is loading until the check for a restored one has ended`() = runTest(dispatcher) {
        restore.checked.value = false
        val viewModel = library()
        watch(viewModel.ui)
        assertEquals(Loaded.Loading, viewModel.ui.value)
        restore.checked.value = true
        runCurrent()
        val overview = viewModel.ui.ready()
        assertEquals(2, overview.favourites)
        assertEquals(listOf("Low Signal", "Idris"), overview.favouriteCovers.map { it.name })
        assertEquals("Late", overview.playlists.single().name)
        assertEquals(5, overview.recent.size)
    }

    @Test
    fun `nothing anywhere is an empty library`() = runTest(dispatcher) {
        favourites.all.value = emptyList()
        playlists.all.value = emptyList()
        history.all.value = emptyList()
        val viewModel = library()
        watch(viewModel.ui)
        assertTrue(viewModel.ui.ready().isEmpty)
    }

    @Test
    fun `a library that can't be read is read again on request`() = runTest(dispatcher) {
        playlists.failing = true
        val viewModel = library()
        watch(viewModel.ui)
        assertEquals(Loaded.Failed, viewModel.ui.value)
        playlists.failing = false
        viewModel.retry()
        runCurrent()
        assertTrue(viewModel.ui.value is Loaded.Ready)
    }

    @Test
    fun `favourites follow the chosen order, which is remembered`() = runTest(dispatcher) {
        val view = InMemoryLibraryView()
        val viewModel = FavouritesViewModel(favourites, view, restore, dispatcher)
        watch(viewModel.ui)
        assertEquals(listOf("bus", "hollow"), viewModel.ui.ready().songs.map { it.id.value })
        viewModel.sortBy(FavouritesSort.TITLE)
        runCurrent()
        assertEquals(listOf("hollow", "bus"), viewModel.ui.ready().songs.map { it.id.value })
        val again = FavouritesViewModel(favourites, view, restore, dispatcher)
        watch(again.ui)
        assertEquals(FavouritesSort.TITLE, again.ui.ready().sort)
    }

    @Test
    fun `a playlist keeps the user's order and is null once it is gone`() = runTest(dispatcher) {
        playlists.all.value = listOf(InMemoryPlaylists.contents(PlaylistId("Late"), "Late", listOf(glasshouse, nightBus, hollow)))
        val viewModel = PlaylistViewModel(playlists, restore, SavedStateHandle(mapOf("id" to "Late")), FakePlaylistRefresh())
        watch(viewModel.ui)
        assertEquals(listOf("glass", "bus", "hollow"), viewModel.ui.ready()!!.songs.map { it.id.value })
        playlists.delete(PlaylistId("Late"))
        runCurrent()
        assertEquals(Loaded.Ready(null), viewModel.ui.value)
    }

    @Test
    fun `recently played has every song, the newest first`() = runTest(dispatcher) {
        val viewModel = RecentlyPlayedViewModel(history, restore)
        watch(viewModel.ui)
        assertEquals((1..9).map { "$it" }, viewModel.ui.ready().map { it.id.value })
    }

    @Test
    fun `downloads show the one being fetched first, failures last, and the kept lists by name`() = runTest(dispatcher) {
        playlists.all.value = listOf(InMemoryPlaylists.contents(PlaylistId("Late"), "Late", listOf(glasshouse, hollow)))
        downloads.songs.value = listOf(
            SongDownload(hollow, DownloadState.FAILED),
            SongDownload(glasshouse, DownloadState.DONE),
            SongDownload(nightBus.copy(id = SongId("w")), DownloadState.WAITING),
            SongDownload(nightBus, DownloadState.WAITING),
        )
        downloads.progress.value = DownloadProgress(nightBus.id, 0.5f, 1, 2)
        downloads.lists.value = mapOf(DownloadOwner.Playlist(PlaylistId("Late")) to ListDownload(kept = true, possible = 2, done = 1))
        val viewModel = library()
        watch(viewModel.ui)
        val shown = viewModel.ui.ready().downloads
        assertEquals(listOf(nightBus.id, SongId("w"), hollow.id), shown.coming.map { it.song.id })
        assertEquals(listOf(glasshouse), shown.done)
        assertEquals(listOf("Late"), shown.lists.map { it.name })
        assertEquals(0.5f, shown.progress?.share)
    }

    private val downloads = FakeDownloads()

    private fun library() = LibraryViewModel(favourites, playlists, history, restore, downloads, FakeServerLibrary())

    private fun <T> StateFlow<Loaded<T>>.ready(): T = (value as Loaded.Ready<T>).value

    private fun TestScope.watch(ui: StateFlow<*>) {
        backgroundScope.launch { ui.collect { } }
        runCurrent()
    }
}
