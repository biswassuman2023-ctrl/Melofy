package com.opentune.app.ui.feature.library

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.details
import com.opentune.app.domain.repository.RestoreProblem
import com.opentune.app.testing.FakeDownloads
import com.opentune.app.testing.FakeLibraryRestore
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.InMemoryFavourites
import com.opentune.app.testing.InMemoryPlayHistory
import com.opentune.app.testing.InMemoryPlaylists
import com.opentune.app.testing.SearchFixtures.glasshouse
import com.opentune.app.testing.SearchFixtures.hollow
import com.opentune.app.testing.SearchFixtures.nightBus
import com.opentune.app.ui.feature.library.LibraryMessage.About
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryActionsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val favourites = InMemoryFavourites(hollow)
    private val playlists = InMemoryPlaylists("Late" to listOf(nightBus, hollow, glasshouse))
    private val history = InMemoryPlayHistory(hollow, nightBus)
    private val restore = FakeLibraryRestore()
    private val player = FakePlaybackController()
    private val viewModel by lazy { LibraryActionsViewModel(favourites, playlists, history, restore, player, downloads) }
    private val downloads = FakeDownloads()
    private val messages = mutableListOf<LibraryMessage>()
    private val late = PlaylistId("Late")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `asking for a download is confirmed, and a refusal is told`() = running {
        viewModel.keepDownload(hollow.details())
        viewModel.keepList(DownloadOwner.Playlist(late))
        viewModel.releaseList(DownloadOwner.Playlist(late))
        viewModel.removeDownload(hollow.details())
        settle()
        val list = DownloadOwner.Playlist(late)
        assertEquals(listOf("keep ${hollow.id}", "keep $list", "release $list", "remove ${hollow.id}"), downloads.asked)
        assertEquals(listOf<About>(About.Downloading(hollow.title)), told())
        downloads.fails = true
        viewModel.keepDownload(hollow.details())
        settle()
        assertEquals(About.NotDownloaded, told().last())
    }

    @Test
    fun `the star shows the wish at once and saves it without a word`() = running {
        favourites.writeTakes = 1_000
        val star = starOf(nightBus.id)
        viewModel.star(nightBus.details(), true)
        runCurrent()
        assertEquals(listOf(false, true), star)
        assertEquals(emptyList<String>(), favourites.writes)
        settle()
        assertEquals(listOf(false, true), star) // no flicker when the save lands
        assertEquals(listOf("add bus"), favourites.writes)
        assertEquals(emptyList<LibraryMessage>(), messages)
    }

    @Test
    fun `of several quick taps the last one wins`() = running {
        favourites.writeTakes = 1_000
        val star = starOf(nightBus.id)
        listOf(true, false, true, false, true).forEach {
            viewModel.star(nightBus.details(), it)
            advanceTimeBy(100)
        }
        settle()
        assertEquals(true, star.last())
        assertEquals(true, favourites.all.value.any { it.song.id == nightBus.id })
        // One save was under way; only the newest wish followed it.
        assertEquals(listOf("add bus", "add bus"), favourites.writes)
        listOf(false, true, false).forEach { viewModel.star(nightBus.details(), it) }
        settle()
        assertEquals(false, star.last())
        assertEquals(false, favourites.all.value.any { it.song.id == nightBus.id })
    }

    @Test
    fun `a star that can't be saved goes back, and the user is told which way it failed`() = running {
        favourites.failing = true
        val star = starOf(nightBus.id)
        val filled = starOf(hollow.id)
        viewModel.star(nightBus.details(), true)
        settle()
        assertEquals(listOf(false, true, false), star)
        assertEquals(listOf<About>(About.FavouriteNotAdded), told())
        viewModel.star(hollow.details(), false)
        settle()
        assertEquals(listOf(true, false, true), filled)
        assertEquals(listOf(About.FavouriteNotAdded, About.FavouriteNotRemoved), told())
    }

    @Test
    fun `a save belongs to the song it was made for, whatever plays by then`() = running {
        favourites.writeTakes = 1_000
        val first = starOf(nightBus.id)
        viewModel.star(nightBus.details(), true)
        advanceTimeBy(200)
        val second = starOf(glasshouse.id)
        runCurrent()
        assertEquals(listOf(false), second)
        viewModel.star(glasshouse.details(), true)
        settle()
        assertEquals(listOf(false, true), first)
        assertEquals(listOf(false, true), second)
        assertEquals(setOf("bus", "glass", "hollow"), favourites.all.value.map { it.song.id.value }.toSet())
    }

    @Test
    fun `a menu tells what it did, and undo keeps the time the song was added`() = running {
        viewModel.addToFavourites(nightBus.details())
        settle()
        assertEquals(About.FavouriteAdded("Night Bus Home"), told().last())
        assertNull(messages.last().undo)
        val added = favourites.all.value.first { it.song.id == hollow.id }.addedAt
        viewModel.removeFromFavourites(hollow.details())
        settle()
        assertEquals(About.FavouriteRemoved("Hollow"), told().last())
        assertEquals(false, favourites.all.value.any { it.song.id == hollow.id })
        messages.last().undo!!()
        settle()
        assertEquals(added, favourites.all.value.first { it.song.id == hollow.id }.addedAt)
    }

    @Test
    fun `adding a song to a playlist twice says it is already there`() = running {
        viewModel.createPlaylist("Morning")
        settle()
        val morning = playlists.all.value.first().playlist
        viewModel.addToPlaylist(morning, hollow.details())
        viewModel.addToPlaylist(morning, hollow.details())
        settle()
        assertEquals(
            listOf(About.PlaylistCreated("Morning"), About.AddedToPlaylist("Hollow", "Morning"), About.AlreadyInPlaylist("Hollow", "Morning")),
            told(),
        )
    }

    @Test
    fun `the picker can put the song in a new playlist`() = running {
        viewModel.choosePlaylist(hollow.details())
        assertEquals(hollow.id, viewModel.songToPlace.value?.id)
        viewModel.stopChoosing()
        viewModel.createPlaylist("New", hollow.details())
        settle()
        assertNull(viewModel.songToPlace.value)
        assertEquals(listOf(hollow.id), playlists.songsOf(PlaylistId("New")).map { it.id })
        assertEquals(About.AddedToPlaylist("Hollow", "New"), told().last())
    }

    @Test
    fun `undo puts a playlist's song back in its place`() = running {
        viewModel.removeFromPlaylist(late, hollow)
        settle()
        assertEquals(listOf("bus", "glass"), playlists.songsOf(late).map { it.id.value })
        messages.last().undo!!()
        settle()
        assertEquals(listOf("bus", "hollow", "glass"), playlists.songsOf(late).map { it.id.value })
    }

    @Test
    fun `a playlist is renamed, reordered and deleted`() = running {
        viewModel.renamePlaylist(late, "Later")
        viewModel.moveInPlaylist(late, glasshouse.id, null)
        settle()
        assertEquals("Later", playlists.all.value.single().playlist.name)
        assertEquals(listOf("glass", "bus", "hollow"), playlists.songsOf(late).map { it.id.value })
        viewModel.deletePlaylist(playlists.all.value.single().playlist)
        settle()
        assertEquals(0, playlists.all.value.size)
        assertEquals(listOf<About>(About.PlaylistDeleted("Later")), told())
    }

    @Test
    fun `a change that can't be saved says so`() = running {
        playlists.failing = true
        history.failing = true
        viewModel.renamePlaylist(late, "Later")
        viewModel.clearHistory()
        settle()
        assertEquals(listOf<About>(About.NotSaved, About.NotSaved), told())
    }

    @Test
    fun `a song leaves recently played with undo, and clearing takes the rest`() = running {
        viewModel.removeFromHistory(hollow)
        settle()
        assertEquals(listOf(nightBus.id), history.all.value.map { it.song.id })
        messages.last().undo!!()
        settle()
        assertEquals(listOf(hollow.id, nightBus.id), history.all.value.map { it.song.id })
        viewModel.clearHistory()
        settle()
        assertEquals(0, history.all.value.size)
    }

    @Test
    fun `a list plays from the song pressed, in order, or shuffled from any song`() = running {
        val songs = playlists.songsOf(late)
        viewModel.playFrom(songs, hollow)
        settle()
        viewModel.playAll(songs)
        settle()
        viewModel.random = object : Random() {
            override fun nextBits(bitCount: Int) = 0
            override fun nextInt(until: Int) = 2
        }
        viewModel.shuffle(songs)
        settle()
        viewModel.playAll(emptyList())
        viewModel.shuffle(emptyList())
        settle()
        assertEquals(
            listOf(
                "play [bus, hollow, glass] from 1",
                "play [bus, hollow, glass] from 0", "setShuffle false",
                "play [bus, hollow, glass] from 2", "setShuffle true",
            ),
            player.commands,
        )
        assertEquals(emptyList<LibraryMessage>(), messages)
    }

    @Test
    fun `queue commands are confirmed, and a player out of reach is told`() = running {
        viewModel.playNow(hollow)
        viewModel.playNext(hollow)
        viewModel.addToQueue(hollow)
        settle()
        assertEquals(listOf(About.PlaysNext("Hollow"), About.AddedToQueue("Hollow")), told())
        player.answer = AppResult.Failure(AppError.Unexpected(null))
        viewModel.playNow(hollow)
        settle()
        assertEquals(About.PlayerOutOfReach, told().last())
    }

    @Test
    fun `a backup that couldn't be restored is told once`() = running {
        restore.problem.value = RestoreProblem.DAMAGED
        settle()
        assertEquals(listOf<About>(About.NotRestored(RestoreProblem.DAMAGED)), told())
        assertEquals(1, restore.told)
    }

    /** Waits for the work, then for what collects in the background, which `advanceUntilIdle` leaves out. */
    private fun TestScope.settle() {
        advanceUntilIdle()
        runCurrent()
    }

    private fun told() = messages.map { it.about }

    private fun TestScope.starOf(id: SongId): List<Boolean> {
        val shown = mutableListOf<Boolean>()
        backgroundScope.launch { viewModel.favourite(id).collect { shown += it } }
        runCurrent()
        return shown
    }

    private fun running(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        backgroundScope.launch { viewModel.messages.collect { messages += it } }
        runCurrent()
        test()
    }
}
