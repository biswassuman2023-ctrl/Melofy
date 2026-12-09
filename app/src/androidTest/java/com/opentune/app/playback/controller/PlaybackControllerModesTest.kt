package com.opentune.app.playback.controller

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** End of queue, repeat and shuffle, measured on the real service's Media3 player. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlaybackControllerModesTest {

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
    fun repeatCyclesOffAllOneOff() {
        rig.ok { addToQueue(rig.songs("a")) }
        assertEquals(RepeatMode.OFF, rig.state.repeatMode)

        val seen = (1..3).map {
            rig.ok { cycleRepeat() }
            rig.state.repeatMode
        }

        assertEquals(listOf(RepeatMode.ALL, RepeatMode.ONE, RepeatMode.OFF), seen)
    }

    @Test
    fun withRepeatOffTheQueueEndsAndPlayRestartsTheLastSong() {
        rig.ok { play(rig.songs("a", "b", toneMs = 1_000), startIndex = 0) }

        val ended = rig.await("ended") { it.status == PlayerStatus.ENDED }
        assertEquals("b", ended.currentEntry?.songId?.value)
        assertFalse(ended.isPlaying)

        rig.ok { playPause() }
        rig.awaitPlaying("b")
    }

    @Test
    fun repeatOneReplaysTheCurrentSong() {
        rig.ok { addToQueue(rig.songs("a", "b", toneMs = 1_000)) }
        rig.ok { cycleRepeat() }
        rig.ok { cycleRepeat() }
        assertEquals(RepeatMode.ONE, rig.state.repeatMode)

        rig.ok { playPause() }
        Thread.sleep(3_500)

        assertEquals("a", rig.state.currentEntry?.songId?.value)
        assertTrue(rig.state.isPlaying)
        assertTrue("a was not repeated", rig.state.status != PlayerStatus.ENDED)
    }

    @Test
    fun repeatAllWrapsToTheFirstSong() {
        rig.ok { addToQueue(rig.songs("a", "b", toneMs = 1_000)) }
        rig.ok { cycleRepeat() }
        rig.ok { playPause() }

        rig.awaitPlaying("b")
        rig.awaitPlaying("a")
        assertEquals(RepeatMode.ALL, rig.state.repeatMode)
    }

    @Test
    fun shuffleKeepsTheCurrentSongFirstAndTheQueueInPlaylistOrder() {
        val ids = arrayOf("a", "b", "c", "d", "e", "f", "g", "h")
        rig.ok { play(rig.songs(*ids), startIndex = 3) }
        rig.awaitPlaying("d")

        rig.ok { setShuffle(true) }

        assertTrue(rig.await("shuffled") { it.shuffleEnabled }.shuffleEnabled)
        rig.awaitTrue("current (index 3) not first in the shuffled order") { rig.shuffledOrder().firstOrNull() == 3 }
        assertEquals((0 until 8).toSet(), rig.shuffledOrder().toSet())
        rig.assertQueue(*ids, current = "d")

        rig.ok { setShuffle(false) }
        val unshuffled = rig.await("unshuffled") { !it.shuffleEnabled }
        assertEquals("d", unshuffled.currentEntry?.songId?.value)
    }

    @Test
    fun queueChangesWhileShuffledKeepTheCurrentSong() {
        rig.ok { play(rig.songs("a", "b", "c", "d", "e"), startIndex = 2) }
        rig.awaitPlaying("c")
        rig.ok { setShuffle(true) }
        rig.awaitTrue("current (index 2) not first after shuffle on") { rig.shuffledOrder().firstOrNull() == 2 }

        rig.ok { addToQueue(rig.songs("x")) }
        rig.ok { playNext(rig.songs("y")) }
        rig.ok { remove(rig.id("a")) }
        rig.ok { move(rig.id("b"), after = rig.id("e")) }

        rig.assertQueue("c", "y", "d", "e", "b", "x", current = "c")
        // Deliberately immediate (3H decision 4): the queue edits must not stop playback even briefly.
        rig.check("not playing right after the queue edits", rig.state.isPlaying)
        assertEquals(6, rig.shuffledOrder().size)
        // Added songs go after the current one (never among the songs already played), so it stays first.
        rig.awaitTrue("current not first in the shuffled order after the adds") { rig.shuffledOrder().firstOrNull() == rig.state.currentIndex }

        rig.ok { remove(rig.id("c")) } // current song removed while shuffled
        val after = rig.await("moved on") { it.isPlaying && it.currentEntry?.songId?.value != "c" }
        val current = after.currentIndex ?: -1
        rig.awaitTrue("new current not first in the shuffled order") { rig.shuffledOrder().firstOrNull() == current }
    }

    @Test
    fun replacingTheQueueWhileShuffledStartsAtTheChosenSong() {
        rig.ok { play(rig.songs("a", "b", "c"), startIndex = 0) }
        rig.awaitPlaying("a")
        rig.ok { setShuffle(true) }

        rig.ok { play(rig.songs("p", "q", "r", "s", "t"), startIndex = 3) }

        rig.awaitPlaying("s")
        rig.assertQueue("p", "q", "r", "s", "t")
        rig.awaitTrue("current (index 3) not first in the shuffled order") { rig.shuffledOrder().firstOrNull() == 3 }
    }

    private object ServiceTestHarness {
        fun waitUntil(condition: () -> Boolean) = com.opentune.app.playback.testing.ServiceTestHarness.waitUntil(5_000, condition)
    }
}
