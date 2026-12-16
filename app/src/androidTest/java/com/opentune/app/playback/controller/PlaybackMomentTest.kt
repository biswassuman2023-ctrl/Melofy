package com.opentune.app.playback.controller

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.core.common.result.AppResult
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The clock lyrics follow, against the real service: finer than the published position, and never its own. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlaybackMomentTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream

    private lateinit var rig: QueueRig

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream).also { it.start() }
    }

    @After
    fun tearDown() = rig.stop()

    @Test
    fun itMovesBetweenThePublishedPositionsAndStopsWithThem() {
        rig.ok { play(rig.songs("a", "b"), startIndex = 0) }
        rig.awaitPlaying("a")
        rig.awaitTrue("the song is moving") { moment().position > 500.milliseconds }

        val read = (1..20).map { Thread.sleep(50); moment() }
        assertTrue(read.all { it.songId?.value == "a" && it.advancing })
        val positions = read.map { it.position }
        assertTrue("finer than every half second: $positions", positions.distinct().size > 10)
        assertTrue("never jumps while playing: $positions", positions.zipWithNext().all { (a, b) -> b - a in -STEP..STEP })

        rig.ok { playPause() }
        rig.awaitTrue("paused") { !moment().advancing }
        Thread.sleep(SETTLE_MILLIS)
        val paused = moment().position
        Thread.sleep(SETTLE_MILLIS)
        assertClose(paused, moment().position, 50.milliseconds)
    }

    @Test
    fun aSeekAndAnotherSongAreJumps() {
        rig.ok { play(rig.songs("a", "b"), startIndex = 0) }
        rig.awaitPlaying("a")
        rig.ok { playPause() }
        rig.awaitTrue("paused") { !moment().advancing }
        val before = moment().jumps

        assertTrue(rig.run { seekTo(12.seconds) } is AppResult.Success)
        rig.awaitTrue("at 12 s") { moment().position == 12.seconds }
        val sought = moment().jumps
        assertTrue("a seek is a jump", sought > before)
        assertFalse(moment().advancing)

        rig.ok { skipToNext() }
        rig.awaitTrue("b is current") { moment().songId?.value == "b" }
        assertTrue("another song is a jump", moment().jumps > sought)
        assertEquals(Duration.ZERO, moment().position)
    }

    private fun moment(): PlaybackMoment {
        lateinit var now: PlaybackMoment
        InstrumentationRegistry.getInstrumentation().runOnMainSync { now = controller.moment() }
        return now
    }

    private fun assertClose(expected: Duration, actual: Duration, by: Duration) =
        assertTrue("$actual should be within $by of $expected", (actual - expected).absoluteValue <= by)

    private companion object {
        const val SETTLE_MILLIS = 700L

        /** The emulators stall now and then; a real jump is far larger. */
        val STEP = 900.milliseconds
    }
}
