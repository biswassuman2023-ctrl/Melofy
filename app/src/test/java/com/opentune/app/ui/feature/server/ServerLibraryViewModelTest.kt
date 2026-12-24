package com.opentune.app.ui.feature.server

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AlbumOrder
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.ServerAlbum
import com.opentune.app.domain.model.ServerArtist
import com.opentune.app.domain.model.ServerFolder
import com.opentune.app.domain.model.ServerPart
import com.opentune.app.testing.FakeServerLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ServerLibraryViewModelTest {

    /** 250 albums, given 100 at a time. Between two parts one can be added in front, as while music is copied to the server. */
    private class Shelf : FakeServerLibrary(MusicServer("https://music.test", "sam")) {
        val asked = ArrayList<String>()
        var albums = (1..250).map { ServerAlbum("$it", "Album $it", null, null, null, null) }
        var problem: AppError? = null

        override suspend fun folders() = AppResult.Success(listOf(ServerFolder("0", "Music"), ServerFolder("1", "Books")))
        override suspend fun albums(folder: String?, order: AlbumOrder, after: Int): AppResult<ServerPart<ServerAlbum>> {
            asked += "albums $folder $order $after"
            problem?.let { return AppResult.Failure(it) }
            val part = albums.drop(after).take(100)
            return AppResult.Success(ServerPart(part, part.size == 100))
        }
        override suspend fun artists(folder: String?): AppResult<List<ServerArtist>> {
            asked += "artists $folder"
            return AppResult.Success(listOf(ServerArtist("1", "Abel", 1, null)))
        }
    }

    private val shelf = Shelf()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model() = ServerLibraryViewModel(shelf).also { model -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.ui.collect { } } }

    @Test
    fun `the next part comes when it is wanted, until there is none, and nothing is shown twice`() = runTest {
        val model = model()
        assertEquals(100, model.ui.value.list.albums.size)
        assertEquals(2, model.ui.value.folders.size)
        shelf.albums = listOf(ServerAlbum("new", "New", null, null, null, null)) + shelf.albums
        model.more()
        assertEquals("album 100 came again and is shown once", 199, model.ui.value.list.albums.size)
        model.more()
        model.more()
        assertEquals((1..250).map { "$it" }, model.ui.value.list.albums.map { it.id })
        assertEquals("three parts, and no asking past the end", listOf(0, 100, 200), shelf.asked.map { it.substringAfterLast(' ').toInt() })
    }

    @Test
    fun `a part that fails leaves what is there, and only Try again asks again`() = runTest {
        val model = model()
        shelf.problem = AppError.Network
        model.more()
        model.more()
        assertEquals(100, model.ui.value.list.albums.size)
        assertEquals(AppError.Network, model.ui.value.list.problem)
        assertEquals("scrolling on doesn't press for it", 2, shelf.asked.size)
        shelf.problem = null
        model.retry()
        assertEquals(200, model.ui.value.list.albums.size)
        assertNull(model.ui.value.list.problem)
    }

    @Test
    fun `each view, library and order has its own list, asked for once`() = runTest {
        val model = model()
        val look = model.ui.value.look
        model.show(look.copy(view = ServerView.ARTISTS))
        assertEquals("Abel", model.ui.value.list.artists.single().name)
        model.show(look.copy(folder = "1", order = AlbumOrder.NEWEST))
        model.show(look)
        model.show(look.copy(view = ServerView.ARTISTS, order = AlbumOrder.NEWEST))
        assertEquals(listOf("albums null NAME 0", "artists null", "albums 1 NEWEST 0"), shelf.asked)
        shelf.server.value = null
        assertNull(model.ui.value.server)
    }
}
