package com.opentune.app.playback.controller

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Queue commands through [MediaPlaybackController] against the real service and Media3 playlist. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlaybackControllerQueueTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream

    private lateinit var rig: QueueRig

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream).also {
            it.start()
            it.watchService() // 3H: records the service's own player events for failure reports
        }
    }

    @After
    fun tearDown() = rig.stop()

    @Test
    fun addingToAnEmptyQueuePreparesWithoutPlaying() {
        rig.ok { addToQueue(rig.songs("a", "b")) }

        val state = rig.await("prepared") { it.status == PlayerStatus.READY }
        rig.assertQueue("a", "b", current = "a")
        assertFalse(state.playWhenReady)
        assertFalse(state.isPlaying)
        assertEquals(ConnectionStatus.CONNECTED, state.connection)
    }

    @Test
    fun theQueueIsReadAgainOnlyWhenItChanges() {
        rig.ok { play(rig.songs("a", "b"), startIndex = 0) }
        rig.awaitPlaying("a")
        val first = rig.await("moving") { it.position >= 1.seconds }
        val later = rig.await("a second on") { it.position >= first.position + 1.seconds }
        assertSame("the same songs", first.queue, later.queue)

        rig.ok { addToQueue(rig.songs("c")) }
        rig.assertQueue("a", "b", "c", current = "a")
        rig.ok { remove(rig.id("b")) }
        rig.assertQueue("a", "c", current = "a")
    }

    @Test
    fun playReplacesTheQueueKeepsFirstCopiesAndStartsAtTheChosenSong() {
        val (a, b, c) = rig.songs("a", "b", "c")
        rig.ok { addToQueue(rig.songs("old")) }

        rig.ok { play(listOf(a, b, a, c), startIndex = 3) }

        rig.awaitPlaying("c")
        rig.assertQueue("a", "b", "c", current = "c")
        assertEquals(2, rig.state.currentIndex)
    }

    @Test
    fun playNowInsertsAfterTheCurrentSongOrSelectsAQueuedOne() {
        rig.ok { play(rig.songs("a", "b", "c"), startIndex = 0) }
        rig.awaitPlaying("a")

        rig.ok { playNow(rig.song("x")) }
        rig.awaitPlaying("x")
        rig.assertQueue("a", "x", "b", "c")

        rig.ok { playNow(rig.song("c")) }
        rig.awaitPlaying("c")
        rig.assertQueue("a", "x", "b", "c")
    }

    @Test
    fun playNextAndAddToQueueMoveQueuedSongsInsteadOfCopyingThem() {
        rig.ok { play(rig.songs("a", "b", "c", "d"), startIndex = 1) }
        rig.awaitPlaying("b")

        rig.ok { playNext(rig.songs("d", "x")) }
        rig.assertQueue("a", "b", "d", "x", "c", current = "b")

        rig.ok { addToQueue(rig.songs("a", "y", "b")) }
        rig.assertQueue("b", "d", "x", "c", "a", "y", current = "b")
        assertTrue(rig.state.isPlaying)
    }

    @Test
    fun removingAnotherSongKeepsTheCurrentOnePlaying() {
        rig.ok { play(rig.songs("a", "b", "c"), startIndex = 1) }
        rig.awaitPlaying("b")

        rig.ok { remove(rig.id("a")) }

        rig.assertQueue("b", "c", current = "b")
        assertEquals(0, rig.state.currentIndex)
        assertTrue(rig.state.isPlaying)
    }

    @Test
    fun removingTheCurrentSongMovesToTheNextOneAndKeepsPlaying() {
        rig.ok { play(rig.songs("a", "b", "c"), startIndex = 1) }
        rig.awaitPlaying("b")

        rig.ok { remove(rig.id("b")) }

        rig.assertQueue("a", "c")
        rig.awaitPlaying("c")
    }

    @Test
    fun removingTheCurrentLastSongEndsTheQueueOnTheNewLastSong() {
        rig.ok { play(rig.songs("a", "b"), startIndex = 1) }
        rig.awaitPlaying("b")

        rig.ok { remove(rig.id("b")) }

        // Measured Media3 behaviour: the new last song becomes current and the player ends.
        val state = rig.await("ended") { it.status == PlayerStatus.ENDED }
        rig.assertQueue("a", current = "a")
        assertFalse(state.isPlaying)
    }

    @Test
    fun movingWhilePlayingKeepsTheCurrentSongPlaying() {
        rig.ok { play(rig.songs("a", "b", "c", "d"), startIndex = 1) }
        rig.awaitPlaying("b")
        fun bOpens() = upstream.openedSpecs.count { it.uri.toString() == rig.url("b") }
        val opensBefore = bOpens()

        rig.ok { move(rig.id("b"), after = rig.id("d")) }
        rig.ok { move(rig.id("a"), after = rig.id("c")) }

        rig.assertQueue("c", "a", "d", "b", current = "b")
        assertEquals(3, rig.state.currentIndex)
        assertTrue(rig.state.isPlaying)
        assertEquals("the current song was reopened", opensBefore, bOpens())
    }

    @Test
    fun nextAndPreviousFollowMedia3Rules() {
        rig.ok { play(rig.songs("a", "b", "c"), startIndex = 0) }
        rig.awaitPlaying("a")

        rig.ok { skipToNext() }
        rig.awaitPlaying("b")
        rig.await("more than 3 s in", timeoutMs = 10_000) { it.position > 3.5.seconds }

        rig.ok { skipToPrevious() } // restarts b
        val restarted = rig.await("b restarted") { it.position < 2.seconds && it.currentEntry?.songId?.value == "b" }
        assertEquals(1, restarted.currentIndex)

        rig.ok { skipToPrevious() } // goes back to a
        rig.awaitPlaying("a")
    }

    @Test
    fun skipToQueueItemPlaysThatSong() {
        rig.ok { addToQueue(rig.songs("a", "b", "c")) }

        rig.ok { skipToQueueItem(rig.id("c")) }

        rig.awaitPlaying("c")
    }

    @Test
    fun clearingEmptiesAndStopsAndANewQueueReplacesIt() {
        rig.ok { play(rig.songs("a", "b"), startIndex = 0) }
        rig.awaitPlaying("a")

        rig.ok { clearQueue() }
        val cleared = rig.await("cleared") { it.queue.isEmpty() && !it.isPlaying }
        assertNull(cleared.currentIndex)
        assertEquals(PlayerStatus.IDLE, cleared.status)

        rig.ok { play(rig.songs("c", "d"), startIndex = 1) }
        rig.awaitPlaying("d")
        rig.assertQueue("c", "d")
    }

    @Test
    fun unknownSongsAndAnEmptyQueueAreRefusedWithoutChanges() {
        rig.ok { addToQueue(rig.songs("a", "b")) }

        assertTrue(rig.run { remove(rig.id("gone")) } is AppResult.Failure)
        assertTrue(rig.run { move(rig.id("a"), after = rig.id("gone")) } is AppResult.Failure)
        assertTrue(rig.run { skipToQueueItem(rig.id("gone")) } is AppResult.Failure)
        assertTrue(rig.run { play(emptyList()) } is AppResult.Failure)
        rig.assertQueue("a", "b")

        rig.ok { clearQueue() }
        assertTrue(rig.run { playPause() } is AppResult.Failure)
        assertTrue(rig.run { seekTo(1.seconds) } is AppResult.Failure)
    }

    @Test
    fun playPauseTogglesAndPositionAdvancesWhilePlaying() {
        rig.ok { play(rig.songs("a"), startIndex = 0) }
        rig.awaitPlaying("a")
        rig.await("position polled") { it.position > 1.seconds }

        rig.ok { playPause() }
        val paused = rig.await("paused") { !it.isPlaying }
        Thread.sleep(1_200)
        assertEquals(paused.position.inWholeSeconds, rig.state.position.inWholeSeconds)

        rig.ok { playPause() }
        rig.awaitPlaying("a")
        rig.ok { seekTo(20.seconds) }
        rig.await("seeked") { it.position >= 20.seconds }
    }
}
