package com.opentune.app.playback.history

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.repository.HistorySettingRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The play history, written by the real service while it plays short generated tones. A tone of
 * [TONE_MS] counts once half of it has been heard; the 30 seconds of longer songs, and of songs
 * of unknown length, are `PlayTimerTest`'s.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlayHistoryRecorderTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream
    @Inject lateinit var database: OpenTuneDatabase
    @Inject lateinit var history: PlayHistoryRepository
    @Inject lateinit var setting: HistorySettingRepository

    private lateinit var rig: QueueRig

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream)
        rig.start()
    }

    @After
    fun tearDown() = rig.stop()

    @Test
    fun aSongCountsOnceAfterHalfOfIt() {
        rig.ok { play(known("a", "b"), 0) }
        rig.awaitPlaying("a")
        Thread.sleep(TONE_MS / 4)
        assertEquals(emptyMap<String, Int>(), plays())
        awaitPlays("a" to 1)
        rig.ok { playPause() }
        rig.ok { playPause() }
        rig.awaitPlaying("b")
        awaitPlays("a" to 1, "b" to 1)
    }

    @Test
    fun aPausedSongAndSkippedOnesDoNotCount() {
        rig.ok { play(known("a", "b", "c"), 0) }
        rig.awaitPlaying("a")
        rig.ok { skipToNext() }
        rig.awaitPlaying("b")
        rig.ok { playPause() }
        rig.await("paused") { !it.isPlaying }
        Thread.sleep(TONE_MS)
        assertEquals(emptyMap<String, Int>(), plays())
    }

    @Test
    fun seekingToTheEndIsNotListening() {
        rig.ok { play(known("a"), 0) }
        rig.awaitPlaying("a")
        rig.ok { seekTo((TONE_MS / 1000 - 1).seconds) }
        rig.await("ended") { !it.isPlaying && it.status == com.opentune.app.playback.controller.PlayerStatus.ENDED }
        Thread.sleep(500)
        assertEquals(emptyMap<String, Int>(), plays())
    }

    @Test
    fun everyRepeatOfASongCounts() {
        rig.ok { cycleRepeat() }
        rig.ok { cycleRepeat() } // this song
        rig.ok { play(known("a"), 0) }
        rig.awaitPlaying("a")
        awaitPlays("a" to 2)
    }

    @Test
    fun aSongThatFailsDoesNotCountAndTheNextOneDoes() {
        rig.answers["a"] = AppResult.Failure(AppError.NotFound)
        rig.ok { play(known("a", "b"), 0) }
        rig.awaitPlaying("b")
        awaitPlays("b" to 1)
    }

    @Test
    fun itWorksWithNoAppConnectedAndARestoredQueueDoesNotCount() {
        rig.ok { play(known("a"), 0) }
        rig.awaitPlaying("a")
        rig.stopCollecting()
        rig.disconnect()
        awaitPlays("a" to 1)
        rig.stopServiceKeepingQueue()
        rig.startCollecting()
        rig.await("restored") { it.queue.isNotEmpty() }
        Thread.sleep(TONE_MS)
        assertEquals(mapOf("a" to 1), plays())
    }

    @Test
    fun switchedOffNothingIsRecordedAndWhatIsThereStays() {
        rig.ok { play(known("a", "b"), 0) }
        rig.awaitPlaying("a")
        awaitPlays("a" to 1)
        runBlocking { setting.setRememberPlays(false) }
        rig.awaitPlaying("b")
        Thread.sleep(TONE_MS)
        assertEquals(mapOf("a" to 1), plays())
    }

    @Test
    fun aHistoryThatCantBeWrittenNeverDisturbsPlayback() {
        rig.ok { play(rig.songs("a", "b", toneMs = TONE_MS.toInt()), 0) } // unknown to Melofy, so saving fails
        rig.awaitPlaying("b")
        assertEquals(emptyMap<String, Int>(), plays())
    }

    /** Songs with an identity, as every song from a search has. */
    private fun known(vararg ids: String): List<Song> = rig.songs(*ids, toneMs = TONE_MS.toInt()).onEach { song ->
        runBlocking { song.refs.forEach { database.songIdentityDao().insert(SongIdentityEntity(song.id.value, it.providerId.value, it.externalId)) } }
    }

    private fun plays(): Map<String, Int> = runBlocking {
        (history.recentlyPlayed().first() as AppResult.Success).value.associate { it.song.id.value to it.playCount }
    }

    private fun awaitPlays(vararg expected: Pair<String, Int>) {
        ServiceTestHarness.waitUntil(TONE_MS * 4) { plays() == expected.toMap() }
        assertEquals(expected.toMap(), plays())
    }

    private companion object {
        const val TONE_MS = 6_000L
    }
}
