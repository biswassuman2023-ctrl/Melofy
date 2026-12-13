package com.opentune.app.playback.controller

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.PlaybackQueueRepository
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.SavedQueues
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness.onMain
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Queue edits by song id against the real service: always the named song, whatever changed meanwhile. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class QueueEditByIdTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream
    @Inject lateinit var repository: PlaybackQueueRepository

    private lateinit var rig: QueueRig
    private val notFound = AppResult.Failure(AppError.NotFound)

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream)
    }

    @After
    fun tearDown() = rig.stop()

    @Test
    fun editsFollowTheSongsThroughInsertionsMovesAndRemovals() {
        startPlaying("a", "b", "c", "d", current = "b")

        rig.ok { playNext(rig.songs("x", "y")) } // a b x y c d
        rig.ok { remove(rig.id("c")) } // a b x y d
        rig.ok { move(rig.id("d"), after = null) } // d a b x y
        rig.ok { move(rig.id("a"), after = rig.id("y")) } // d b x y a
        rig.ok { remove(rig.id("d")) } // b x y a
        rig.ok { move(rig.id("b"), after = rig.id("x")) } // x b y a
        rig.assertQueue("x", "b", "y", "a", current = "b")
        assertTrue(rig.state.isPlaying)

        // The next commands are planned on the queue the edits left behind.
        rig.ok { playNext(rig.songs("z")) }
        rig.ok { addToQueue(rig.songs("x")) }
        rig.assertQueue("b", "z", "y", "a", "x", current = "b")
    }

    @Test
    fun aSongThatIsGoneIsRefusedAndNothingElseChanges() {
        startPlaying("a", "b", "c", current = "b")
        rig.ok { remove(rig.id("a")) }

        assertEquals(notFound, rig.run { remove(rig.id("a")) })
        assertEquals(notFound, rig.run { move(rig.id("a"), after = null) })
        assertEquals(notFound, rig.run { move(rig.id("c"), after = rig.id("a")) })
        assertEquals(notFound, rig.run { move(rig.id("c"), after = rig.id("c")) })

        rig.assertQueue("b", "c", current = "b")
        assertTrue(rig.state.isPlaying)
    }

    @Test
    fun removingTheSameSongTwiceAtOnceRemovesOnlyThatSong() {
        startPlaying("a", "b", "c", "d", current = "a")

        val results = together({ remove(rig.id("b")) }, { remove(rig.id("b")) })

        assertEquals(listOf(AppResult.Success(Unit), notFound), results)
        rig.assertQueue("a", "c", "d", current = "a")
    }

    @Test
    fun commandsSentTogetherRunInOrder() {
        startPlaying("a", "b", "c", "d", current = "a")

        val results = together(
            { addToQueue(rig.songs("x")) }, // a b c d x
            { move(rig.id("x"), after = rig.id("a")) }, // a x b c d
            { remove(rig.id("b")) }, // a x c d
            { playNext(rig.songs("d", "y")) }, // a d y x c
            { remove(rig.id("x")) }, // a d y c
            { move(rig.id("a"), after = rig.id("c")) }, // d y c a
            { addToQueue(rig.songs("y")) }, // d c a y
        )

        assertTrue("$results", results.all { it is AppResult.Success })
        rig.assertQueue("d", "c", "a", "y", current = "a")
        assertTrue(rig.state.isPlaying)
    }

    /** The app's copy of the queue is out of date here: positions in it belong to other songs. */
    @Test
    fun theServicesOwnQueueDecidesWhenTheControllersCopyIsOutOfDate() {
        startPlaying("a", "b", "c", "d", current = "a")
        val other = rig.rawController()

        val remove = onMain {
            other.moveMediaItem(1, 3) // the service will hold a c d b; the app still shows a b c d
            assertEquals("stale copy", listOf("a", "b", "c", "d"), rig.ids())
            start { remove(rig.id("b")) }
        }
        assertEquals(listOf(AppResult.Success(Unit)), results(listOf(remove)))
        rig.await("a c d") { rig.ids() == listOf("a", "c", "d") }

        val move = onMain {
            other.removeMediaItem(0) // the service will hold c d
            start { move(rig.id("d"), after = null) }
        }
        assertEquals(listOf(AppResult.Success(Unit)), results(listOf(move)))
        rig.await("d c") { rig.ids() == listOf("d", "c") }

        val gone = onMain {
            other.removeMediaItem(0) // d leaves first
            start { remove(rig.id("d")) }
        }
        assertEquals(listOf(notFound), results(listOf(gone)))
        rig.await("c") { rig.ids() == listOf("c") }
    }

    /** Adds are planned on the service's queue and current song too, and never copy a song it already has. */
    @Test
    fun addsUseTheServicesOwnQueueAndCurrentSong() {
        startPlaying("a", "b", "c", "d", current = "a")
        val other = rig.rawController()

        val next = onMain {
            other.seekToDefaultPosition(2) // the service moves on to c; the app still shows a
            assertEquals("stale copy", "a", rig.state.currentEntry?.songId?.value)
            start { playNext(listOf(rig.song("x"), rig.song("b"))) }
        }
        assertEquals(listOf(AppResult.Success(Unit)), results(listOf(next)))
        rig.assertQueue("a", "c", "x", "b", "d", current = "c")

        val add = onMain {
            other.removeMediaItem(0) // a leaves
            start { addToQueue(listOf(rig.song("x"), rig.song("a"))) }
        }
        assertEquals(listOf(AppResult.Success(Unit)), results(listOf(add)))
        rig.assertQueue("c", "b", "d", "x", "a", current = "c")

        val now = onMain {
            other.moveMediaItem(4, 0) // a c b d x
            start { playNow(rig.song("d")) }
        }
        assertEquals(listOf(AppResult.Success(Unit)), results(listOf(now)))
        rig.assertQueue("a", "c", "b", "d", "x", current = "d")

        val skip = onMain {
            other.moveMediaItem(1, 4) // a b d x c
            start { skipToQueueItem(rig.id("c")) }
        }
        assertEquals(listOf(AppResult.Success(Unit)), results(listOf(skip)))
        rig.assertQueue("a", "b", "d", "x", "c", current = "c")
        rig.awaitPlaying("c")
    }

    /** Media3's controller estimates the wrong current song for these moves; the app must never show it. */
    @Test
    fun theCurrentSongNeverFlickersWhileTheQueueIsEdited() {
        startPlaying("a", "b", "c", current = "c")
        val shown = CopyOnWriteArrayList<String?>()
        val watching = CoroutineScope(Dispatchers.Main.immediate)
        watching.launch { controller.state.collect { shown += it.currentEntry?.songId?.value } }

        rig.ok { addToQueue(rig.songs("a")) }
        rig.assertQueue("b", "c", "a", current = "c")
        rig.ok { playNext(rig.songs("b")) }
        rig.assertQueue("c", "b", "a", current = "c")
        rig.ok { move(rig.id("c"), after = rig.id("a")) }
        rig.assertQueue("b", "a", "c", current = "c")
        rig.ok { move(rig.id("b"), after = rig.id("c")) }
        rig.assertQueue("a", "c", "b", current = "c")
        Thread.sleep(700)
        watching.cancel()

        assertEquals("shown: ", setOf<String?>("c"), shown.toSet())
    }

    @Test
    fun aVeryLongListIsAddedInOneEdit() {
        startPlaying("a", current = "a")
        val many = (1..1_500).map { number ->
            Song(SongId("many-$number"), "Song $number", listOf(ArtistCredit("Artist")), null, null, null, setOf(provider.ref("many-$number")))
        }

        rig.ok { addToQueue(many) }

        assertEquals(1_501, rig.ids().size)
        assertEquals("many-1500", rig.ids().last())
        assertEquals("a", rig.state.currentEntry?.songId?.value)
    }

    @Test
    fun editsWhileShuffledKeepTheShuffledOrderOfTheOtherSongs() {
        startPlaying("a", "b", "c", "d", "e", "f", current = "c")
        rig.ok { setShuffle(true) }
        rig.awaitTrue("current first after shuffle on") { shuffledIds().firstOrNull() == "c" && shuffledIds().size == 6 }
        val before = shuffledIds()

        rig.ok { move(rig.id("a"), after = rig.id("f")) }
        rig.ok { move(rig.id("e"), after = null) }
        rig.assertQueue("e", "b", "c", "d", "f", "a", current = "c")
        rig.awaitTrue("moves changed the shuffled order: ${shuffledIds()} != $before") { shuffledIds() == before }

        rig.ok { remove(rig.id("d")) }
        rig.assertQueue("e", "b", "c", "f", "a", current = "c")
        rig.awaitTrue("the removal changed the shuffled order") { shuffledIds() == before - "d" }
        assertTrue(rig.state.isPlaying)
        assertTrue(rig.state.shuffleEnabled)
    }

    @Test
    fun editsKeepThePausedStateAndPosition() {
        startPlaying("a", "b", "c", current = "b")
        // Pause first, then seek: Media3's pause() publishes a clock estimate that the audio clock
        // corrects a few ms later without an event (§3.3), while a seek while paused is exact.
        rig.ok { playPause() }
        rig.await("paused") { !it.playWhenReady }
        rig.ok { seekTo(12.seconds) }
        rig.await("paused at 12 s") { it.position == 12.seconds && it.status == PlayerStatus.READY }
        Thread.sleep(1_200)
        val paused = rig.state
        assertEquals(12.seconds, paused.position)

        rig.ok { move(rig.id("b"), after = rig.id("c")) }
        rig.ok { remove(rig.id("a")) }

        rig.assertQueue("c", "b", current = "b")
        assertFalse(rig.state.playWhenReady)
        Thread.sleep(1_200)
        assertEquals(paused.position, rig.state.position)
    }

    @Test
    fun editsAreSaved() {
        startPlaying("a", "b", "c", "d", current = "b")

        rig.ok { move(rig.id("d"), after = rig.id("a")) }
        rig.ok { remove(rig.id("c")) }

        rig.awaitTrue("edited queue not saved: ${savedIds()}") { savedIds() == listOf("a", "d", "b") }
    }

    @Test
    fun anEditSentWhileTheSavedQueueLoadsAppliesToTheRestoredQueue() {
        seed(SavedQueues.queue("a", "b", "c", current = "b", positionMs = 5_000))
        rig.songs("a", "b", "c")

        rig.start()
        rig.ok { remove(rig.id("a")) }

        rig.await("restored without a") { rig.ids() == listOf("b", "c") }
        assertEquals("b", rig.state.currentEntry?.songId?.value)
        assertEquals(5.seconds, rig.state.position)
        assertEquals(PlayerStatus.IDLE, rig.state.status)
        assertEquals(0, provider.resolveCount)
    }

    @Test
    fun addAndEditsSentTogetherWhileTheSavedQueueLoadsKeepTheirOrder() {
        seed(SavedQueues.queue("a", "b", "c", current = "b"))
        rig.songs("a", "b", "c")
        rig.start()

        val results = together(
            { addToQueue(rig.songs("x")) }, // a b c x
            { move(rig.id("x"), after = rig.id("a")) }, // a x b c
            { remove(rig.id("c")) }, // a x b
        )

        assertTrue("$results", results.all { it is AppResult.Success })
        rig.await("a x b") { rig.ids() == listOf("a", "x", "b") }
    }

    private fun startPlaying(vararg ids: String, current: String) {
        rig.start()
        rig.watchService()
        rig.ok { play(rig.songs(*ids), startIndex = ids.indexOf(current)) }
        rig.awaitPlaying(current)
        rig.await("queue shown") { rig.ids() == ids.toList() }
    }

    /** Sends all [commands] in one main-thread turn, as a fast user would, without waiting in between. */
    private fun together(vararg commands: suspend MediaPlaybackController.() -> AppResult<Unit>): List<AppResult<Unit>> =
        results(onMain { commands.map { start(it) } })

    private fun start(command: suspend MediaPlaybackController.() -> AppResult<Unit>): Deferred<AppResult<Unit>> =
        CoroutineScope(Dispatchers.Main.immediate).async(start = CoroutineStart.UNDISPATCHED) { controller.command() }

    private fun results(commands: List<Deferred<AppResult<Unit>>>) =
        runBlocking { withTimeout(15_000) { commands.awaitAll() } }

    private fun shuffledIds(): List<String> {
        val order = rig.shuffledOrder()
        val player = rig.rawController()
        return onMain { order.filter { it < player.mediaItemCount }.map { player.getMediaItemAt(it).mediaId } }
    }

    private fun savedIds() = runBlocking { repository.load() }.getOrNull()?.entries?.map { it.songId }

    private fun seed(queue: SavedQueue) {
        val result = runBlocking { repository.saveQueue(queue) }
        assertTrue("seeding failed: $result", result is AppResult.Success)
    }
}
