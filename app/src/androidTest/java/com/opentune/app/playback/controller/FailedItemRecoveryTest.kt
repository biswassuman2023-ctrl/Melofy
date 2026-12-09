package com.opentune.app.playback.controller

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.player.PlaybackProblemKind
import com.opentune.app.playback.service.PlaybackServiceEvents
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The service's failed-song recovery (D-3F-2), with songs that can't be found or can't be reached. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class FailedItemRecoveryTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream
    @Inject lateinit var events: PlaybackServiceEvents

    private lateinit var rig: QueueRig
    private val notFound = AppResult.Failure(AppError.NotFound)
    private val offline = AppResult.Failure(AppError.Network)

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream).also { it.start() }
    }

    @After
    fun tearDown() = rig.stop()

    private fun opened(id: String) = upstream.openedSpecs.any { it.uri.toString() == rig.url(id) }

    @Test
    fun anUnavailableSongIsSkippedAndReported() {
        val songs = listOf(rig.song("a", toneMs = 1_000), rig.song("bad"), rig.song("c"))
        rig.answers["bad"] = notFound

        rig.ok { play(songs) }

        rig.awaitPlaying("c")
        val problem = rig.state.problem
        assertEquals(SongId("bad"), problem?.songId)
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, problem?.kind)
        assertTrue(problem?.failure is PlaybackFailure.AllSourcesFailed)
        assertFalse(problem?.stoppedPlayback ?: true)
    }

    @Test
    fun threeFailedSongsInARowStopOnTheThird() {
        val songs = rig.songs("f1", "f2", "f3", "ok")
        listOf("f1", "f2", "f3").forEach { rig.answers[it] = notFound }

        rig.ok { play(songs) }

        val stopped = rig.await("stopped") { it.problem?.stoppedPlayback == true }
        assertEquals("f3", stopped.currentEntry?.songId?.value)
        assertEquals(SongId("f3"), stopped.problem?.songId)
        Thread.sleep(1_500)
        assertEquals(PlayerStatus.IDLE, rig.state.status)
        assertFalse(opened("ok"))
    }

    @Test
    fun aSongThatPlaysResetsTheFailureCount() {
        val songs = listOf(rig.song("f1"), rig.song("f2"), rig.song("ok", toneMs = 1_500), rig.song("f3"), rig.song("f4"), rig.song("end"))
        listOf("f1", "f2", "f3", "f4").forEach { rig.answers[it] = notFound }

        rig.ok { play(songs) }

        rig.awaitPlaying("end", timeoutMs = 20_000)
    }

    @Test
    fun aNetworkFailureStopsOnTheSongAndPlayRetriesIt() {
        val songs = rig.songs("net", "next")
        rig.answers["net"] = offline

        rig.ok { play(songs) }

        val stopped = rig.await("stopped") { it.problem?.stoppedPlayback == true }
        assertEquals(PlaybackProblemKind.NETWORK, stopped.problem?.kind)
        assertEquals("net", stopped.currentEntry?.songId?.value)
        Thread.sleep(1_500)
        assertEquals("net", rig.state.currentEntry?.songId?.value)
        assertFalse(opened("next"))

        rig.answers.remove("net") // connection back
        rig.ok { playPause() }

        rig.awaitPlaying("net")
        assertNull("a stop that was fixed is cleared", rig.state.problem)
    }

    @Test
    fun repeatOneMovesPastAFailingSongInsteadOfLooping() {
        val songs = rig.songs("bad", "ok")
        rig.answers["bad"] = notFound
        rig.ok { addToQueue(songs) }
        rig.ok { cycleRepeat() }
        rig.ok { cycleRepeat() }
        assertEquals(RepeatMode.ONE, rig.state.repeatMode)

        rig.ok { playPause() }

        rig.awaitPlaying("ok")
    }

    @Test
    fun aFailingLastSongWithRepeatOneStopsThere() {
        rig.answers["bad"] = notFound
        rig.ok { addToQueue(rig.songs("bad")) }
        rig.ok { cycleRepeat() }
        rig.ok { cycleRepeat() }

        rig.ok { playPause() }

        rig.await("stopped") { it.problem?.stoppedPlayback == true }
        Thread.sleep(1_500)
        val resolves = provider.resolveCount
        Thread.sleep(2_000)
        assertEquals("the failing song was retried in a loop", resolves, provider.resolveCount)
    }

    @Test
    fun recoveryWorksWithNoAppControllerConnectedThroughPlatformTransport() {
        val songs = listOf(rig.song("a"), rig.song("bad"), rig.song("c"))
        rig.answers["bad"] = notFound
        rig.ok { play(songs) }
        rig.awaitPlaying("a")
        rig.disconnect()

        ServiceTestHarness.shell("cmd media_session dispatch next")

        assertTrue("bad not reported", ServiceTestHarness.waitUntil(15_000) { events.lastProblem.value?.songId == SongId("bad") })
        assertTrue("c not opened", ServiceTestHarness.waitUntil(15_000) { opened("c") })
        rig.ok { setShuffle(false) } // any command reconnects
        rig.awaitPlaying("c")
    }
}
