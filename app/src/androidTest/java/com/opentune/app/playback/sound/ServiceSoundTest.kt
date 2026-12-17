package com.opentune.app.playback.sound

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import com.opentune.app.playback.testing.TestWav
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The sleep timer, the chosen quality and the playing format, against the real service. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ServiceSoundTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream
    @Inject lateinit var settings: PlaybackSettingsRepository
    @Inject lateinit var sound: PlaybackSound

    private lateinit var rig: QueueRig
    private val timer get() = sound.sleepTimer

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream)
    }

    @After
    fun tearDown() = rig.stop()

    @Test
    fun theTimerPausesTheMusicAndPlayGoesOnFromThere() {
        play("a", "b")
        timer.start(2.seconds)
        rig.awaitTrue("paused by the timer") { !rig.state.playWhenReady }
        assertNull("the timer is used up", timer.state.value)
        assertEquals("a", rig.state.currentEntry?.songId?.value)
        rig.ok { playPause() }
        rig.awaitPlaying("a")
    }

    @Test
    fun aCancelledTimerStopsNothing() {
        play("a", "b")
        timer.start(1.seconds)
        timer.cancel()
        Thread.sleep(2_000)
        rig.check("still playing", rig.state.isPlaying)
    }

    @Test
    fun endOfSongStopsBeforeTheNextOneAndPlayGoesOnWithIt() {
        play("a", "b", toneMs = 3_000)
        timer.startAtEndOfSong()
        rig.awaitTrue("stopped at the end") { !rig.state.playWhenReady }
        assertEquals("a", rig.state.currentEntry?.songId?.value)
        rig.awaitTrue("the timer is used up") { timer.state.value == null }
        rig.ok { playPause() }
        rig.awaitPlaying("b")
    }

    @Test
    fun endOfSongAlsoStopsASongOnRepeat() {
        play("a", toneMs = 3_000)
        rig.ok { cycleRepeat() }
        rig.ok { cycleRepeat() }
        rig.awaitTrue("repeating one") { rig.state.repeatMode == RepeatMode.ONE }
        timer.startAtEndOfSong()
        rig.awaitTrue("stopped at the end") { !rig.state.playWhenReady }
        rig.awaitTrue("the timer is used up") { timer.state.value == null }
    }

    @Test
    fun endOfTheLastSongUsesTheTimerUp() {
        play("a", toneMs = 2_000)
        timer.startAtEndOfSong()
        rig.awaitTrue("stopped") { rig.state.status == PlayerStatus.ENDED || !rig.state.playWhenReady }
        rig.awaitTrue("the timer is used up") { timer.state.value == null }
    }

    @Test
    fun theTimerGoesWithTheService() {
        play("a")
        timer.start(600.seconds)
        rig.ok { playPause() }
        rig.awaitTrue("paused") { !rig.state.playWhenReady && !rig.state.isPlaying }
        // Until then Media3 may start the service again for its notification, just after a stop.
        rig.awaitTrue("out of the foreground") { !ServiceTestHarness.isServiceInForeground() }
        rig.stopServiceKeepingQueue()
        rig.awaitTrue("the timer is gone") { timer.state.value == null }
    }

    @Test
    fun aChangedQualityStartsWithTheNextSongAndLeavesTheCurrentOneAlone() {
        save { it.copy(wifiQuality = QualityChoice.LOW, mobileQuality = QualityChoice.LOW) }
        // Long enough that the player doesn't load the next song ahead of time.
        play("a", "b", toneMs = 120_000)
        save { it.copy(wifiQuality = QualityChoice.LOSSLESS, mobileQuality = QualityChoice.LOSSLESS) }
        rig.ok { seekTo(90.seconds) }
        rig.awaitTrue("the seek is heard") { rig.state.isPlaying && rig.state.position > 90.seconds }
        assertEquals(listOf("a" to AudioQuality.LOW), provider.asked.filter { it.first == "a" }.distinct())
        rig.ok { skipToNext() }
        rig.awaitPlaying("b")
        // This source has no lossless, so it is asked for its best.
        assertEquals("b" to AudioQuality.HIGH, provider.asked.last { it.first == "b" })
    }

    @Test
    fun theFormatBelongsToThePlayingSong() {
        rig.start()
        val songs = rig.songs("a", "b")
        upstream.content[rig.url("b")] = TestWav.tone24Bit(5_000)
        rig.ok { play(songs, 0) }
        rig.awaitPlaying("a")
        rig.awaitTrue("a's format") { sound.format.value?.let { it.songId.value == "a" && it.bitDepth == 16 && it.sampleRate == 8_000 } == true }
        // 8,000 × 16 bits.
        assertEquals(128_000.0, checkNotNull(sound.format.value?.bitrate).toDouble(), 500.0)
        rig.ok { skipToNext() }
        rig.awaitPlaying("b")
        rig.awaitTrue("b's format") { sound.format.value?.let { it.songId.value == "b" && it.bitDepth == 24 && it.sampleRate == 48_000 } == true }
    }

    @Test
    fun aServiceStartedWithFloatOutputPlays() {
        save { it.withOutput(OutputFormat.FLOAT_32) }
        play("a")
        rig.awaitTrue("it moves on") { rig.state.position > 1.seconds }
    }

    private fun play(vararg ids: String, toneMs: Int = 30_000) {
        rig.start()
        rig.ok { play(rig.songs(*ids, toneMs = toneMs), 0) }
        rig.awaitPlaying(ids.first())
    }

    private fun save(change: (PlaybackSettings) -> PlaybackSettings) =
        runBlocking { settings.update(change) }
}
