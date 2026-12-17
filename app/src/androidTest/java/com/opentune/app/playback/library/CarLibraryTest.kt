package com.opentune.app.playback.library

import android.content.ComponentName
import android.media.browse.MediaBrowser as PlatformBrowser
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.util.concurrent.ListenableFuture
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.service.OpenTunePlaybackService
import com.opentune.app.playback.service.PlayButtonReceiver
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import com.opentune.app.playback.testing.ServiceTestHarness.context
import com.opentune.app.playback.testing.ServiceTestHarness.onMain
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The saved library browsed and played through the real service, as Android Auto would, but by
 * Melofy's own verified browser: no test can be Android Auto itself.
 */
@OptIn(UnstableApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class CarLibraryTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream
    @Inject lateinit var database: OpenTuneDatabase
    @Inject lateinit var favourites: FavouritesRepository
    @Inject lateinit var playlists: UserPlaylistRepository
    @Inject lateinit var history: PlayHistoryRepository

    private lateinit var rig: QueueRig
    private var browser: MediaBrowser? = null

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream)
        rig.start()
    }

    @After
    fun tearDown() {
        browser?.let { onMain { it.release() } }
        rig.stop()
    }

    @Test
    fun theLibraryIsBrowsedByIdsAndNeverTellsAddresses() {
        val list = runBlocking {
            listOf("a", "b").forEach { (favourites.add(song(it)) as AppResult.Success) }
            (playlists.create("Night Drive", song("c")) as AppResult.Success).value
        }
        val root = ask { it.getLibraryRoot(null) }.value!!
        assertEquals(listOf("favourites", "playlists", "recent"), children(root.mediaId).map { it.mediaId })
        val songs = children(LibraryTree.FAVOURITES)
        assertEquals(setOf("favourites/a", "favourites/b"), songs.map { it.mediaId }.toSet())
        assertTrue(songs.all { it.localConfiguration == null && it.requestMetadata.mediaUri == null })
        assertEquals(listOf("Night Drive"), children(LibraryTree.PLAYLISTS).map { it.mediaMetadata.title.toString() })
        assertEquals(listOf("playlist/$list/c"), children("playlist/$list").map { it.mediaId })
        assertEquals("a page at a time", 1, ask { it.getChildren(LibraryTree.FAVOURITES, 1, 1, null) }.value!!.size)
        assertTrue("there is no such list", ask { it.getChildren("nonsense", 0, 10, null) }.resultCode < 0)
        assertEquals("asking for a list contacts nobody", 0, provider.resolveCount)
    }

    @Test
    fun aChosenSongPlaysItsListFromThere() {
        runBlocking {
            val list = (playlists.create("Late", song("a")) as AppResult.Success).value
            listOf("b", "c").forEach { playlists.add(list, song(it)) }
            set(MediaItem.Builder().setMediaId("playlist/$list/b").build())
        }
        rig.awaitPlaying("b")
        rig.assertQueue("a", "b", "c", current = "b")
    }

    @Test
    fun whatIsNotInTheLibraryIsNeverPlayed() {
        runBlocking { favourites.add(song("a")) }
        rig.ok { play(rig.songs("x"), 0) }
        rig.awaitPlaying("x")
        listOf("favourites/zzz", "https://example.com/a.mp3", "playlist/none/a", "").forEach {
            set(MediaItem.Builder().setMediaId(it).build())
        }
        Thread.sleep(1_000)
        rig.assertQueue("x", current = "x")
    }

    @Test
    fun songsAreFoundByVoiceAndBySearching() {
        runBlocking {
            favourites.add(song("a", "Night Bus Home", "Low Signal"))
            favourites.add(song("b", "Amber", "Idris"))
            history.record(song("c", "Glass", "Idris"))
            playlists.create("Night Drive", song("d", "Dune", "Mere"))
        }
        assertEquals(0, ask { it.search("idris", null) }.resultCode)
        val found = ask { it.getSearchResult("idris", 0, 10, null) }.value!!
        assertEquals(setOf("found/b", "found/c"), found.map { it.mediaId }.toSet())

        say("night drive")
        rig.awaitPlaying("d")
        say("Night Bus, Low Signal")
        rig.awaitPlaying("a")
        rig.assertQueue("a")
        say("")
        rig.await("the favourites") { it.queue.size == 2 }
    }

    @Test
    fun aStrangersBrowserIsTurnedAway() {
        val answered = CountDownLatch(1)
        var connected = false
        val stranger = onMain {
            PlatformBrowser(
                context,
                ComponentName(context, OpenTunePlaybackService::class.java),
                object : PlatformBrowser.ConnectionCallback() {
                    override fun onConnected() {
                        connected = true
                        answered.countDown()
                    }

                    override fun onConnectionFailed() = answered.countDown()
                },
                null,
            ).apply { connect() }
        }
        assertTrue(answered.await(10, TimeUnit.SECONDS))
        assertFalse("only a car or Melofy itself may read the library", connected)
        onMain { stranger.disconnect() }
    }

    @Test
    fun playOnAHeadsetGoesOnWithTheSavedQueueAfterMelofyIsGone() {
        assertFalse("nothing is saved yet", PlayButtonReceiver().shouldStartForegroundService(context, android.content.Intent()))
        rig.ok { play(rig.songs("a", "b"), 1) }
        rig.awaitPlaying("b")
        rig.ok { playPause() }
        rig.await("paused") { !it.isPlaying }
        ServiceTestHarness.waitUntil { !ServiceTestHarness.isServiceInForeground() }
        rig.stopServiceKeepingQueue()
        assertTrue(ServiceTestHarness.waitUntil { PlayButtonReceiver().shouldStartForegroundService(context, android.content.Intent()) })
        assertNull(ServiceTestHarness.serviceRecord())

        ServiceTestHarness.shell("input keyevent KEYCODE_MEDIA_PLAY")
        assertTrue("the service started", ServiceTestHarness.waitUntil(20_000) { ServiceTestHarness.isServiceInForeground() })
        rig.startCollecting()
        rig.awaitPlaying("b")
        rig.assertQueue("a", "b", current = "b")
    }

    /** A song of the library that the scripted provider can play. */
    private suspend fun song(id: String, title: String = "Song $id", artist: String = "Artist"): SongDetails {
        rig.song(id)
        database.songIdentityDao().insert(SongIdentityEntity(id, provider.id.value, id))
        return SongDetails(SongId(id), title, artist)
    }

    private fun say(words: String) =
        set(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(words).build()).build())

    private fun set(item: MediaItem) {
        val browser = browser()
        onMain {
            browser.setMediaItem(item)
            browser.prepare()
            browser.play()
        }
    }

    private fun children(id: String): List<MediaItem> = ask { it.getChildren(id, 0, Int.MAX_VALUE, null) }.value!!

    private fun <T> ask(question: (MediaBrowser) -> ListenableFuture<LibraryResult<T>>): LibraryResult<T> {
        val browser = browser()
        return onMain { question(browser) }.get(10, TimeUnit.SECONDS)
    }

    private fun browser(): MediaBrowser = browser ?: onMain {
        MediaBrowser.Builder(context, SessionToken(context, ComponentName(context, OpenTunePlaybackService::class.java))).buildAsync()
    }.get(10, TimeUnit.SECONDS).also { browser = it }
}
