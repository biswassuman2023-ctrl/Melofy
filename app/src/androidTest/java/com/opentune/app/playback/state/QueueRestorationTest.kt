package com.opentune.app.playback.state

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.repository.PlaybackQueueRepository
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.SavedQueues
import com.opentune.app.playback.testing.SavedQueues.entry
import com.opentune.app.playback.testing.SavedQueues.state
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 3G: the real service restores a queue saved in Room (in-memory, [TestDatabaseModule]) when it
 * starts: paused, unprepared, with no provider contact, and never overwriting a save it did not change.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class QueueRestorationTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController

    @Inject lateinit var provider: ScriptedPlaybackProvider

    @Inject lateinit var upstream: FakeHttpUpstream

    @Inject lateinit var repository: PlaybackQueueRepository

    private lateinit var rig: QueueRig

    @Before
    fun setUp() {
        hiltRule.inject()
        rig = QueueRig(controller, provider, upstream)
        rig.songs("a", "b", "c", "d") // stream content only; nothing is queued yet
    }

    @After
    fun tearDown() = rig.stop()

    @Test
    fun startupRestoresSavedQueuePausedWithoutContactingProviders() {
        seed(SavedQueues.queue("a", "b", "c", current = "b", positionMs = 12_000))

        rig.start()
        val restored = awaitRestored()

        assertEquals(listOf("a", "b", "c"), rig.ids())
        assertEquals("b", restored.currentEntry?.songId?.value)
        assertEquals(12_000L, restored.position.inWholeMilliseconds)
        assertEquals("Song b", restored.currentEntry?.title)
        Thread.sleep(2_000) // give a wrongly started load time to show up
        assertEquals(PlayerStatus.IDLE, rig.state.status)
        assertFalse(rig.state.isPlaying)
        assertFalse(rig.state.playWhenReady)
        assertEquals("no provider request during restore", 0, provider.resolveCount)
        assertTrue("no stream opened during restore", upstream.openedSpecs.isEmpty())
        assertFalse("restored service must not be in the foreground", ServiceTestHarness.isServiceInForeground())
    }

    @Test
    fun playAfterRestoreStartsSavedSongAtSavedPosition() {
        seed(SavedQueues.queue("a", "b", "c", current = "b", positionMs = 12_000))
        rig.start()
        awaitRestored()

        rig.ok { playPause() }

        val playing = rig.awaitPlaying("b")
        assertTrue("position ${playing.position}", playing.position.inWholeMilliseconds >= 12_000)
        assertTrue(provider.resolveCount > 0)
        rig.assertQueue("a", "b", "c", current = "b")
    }

    @Test
    fun damagedRowsAreDroppedAndTheCurrentSongKept() {
        seed(
            SavedQueue(
                listOf(
                    entry("a", 0),
                    entry("b", 1, uri = SavedQueues.uri("x")), // URI of another song
                    entry("c", 2),
                    entry("a", 3), // duplicate
                    entry("d", 4, uri = "https://cdn.test/d"), // not a song URI
                ),
                state(length = 5, currentIndex = 2, currentSongId = "c", positionMs = 5_000),
            ),
        )

        rig.start()
        val restored = awaitRestored()

        rig.assertQueue("a", "c", current = "c")
        assertEquals(5_000L, restored.position.inWholeMilliseconds)
        assertEquals(0, provider.resolveCount)
    }

    @Test
    fun droppedCurrentSongFallsBackToTheNextSongAtTheStart() {
        seed(
            SavedQueue(
                listOf(entry("a", 0), entry("b", 1, uri = "not a uri"), entry("c", 2)),
                state(length = 3, currentIndex = 1, currentSongId = "b", positionMs = 9_000),
            ),
        )

        rig.start()
        val restored = awaitRestored()

        rig.assertQueue("a", "c", current = "c")
        assertEquals(0L, restored.position.inWholeMilliseconds)
    }

    @Test
    fun savedQueueWithNoUsableSongStartsEmptyAndIsLeftAlone() {
        val unusable = SavedQueue(
            listOf(entry("a", 0, uri = "junk"), entry("b", 1, uri = SavedQueues.uri("z"))),
            state(length = 2, currentIndex = 0, currentSongId = "a"),
        )
        seed(unusable)

        rig.start()
        awaitConnectedAndSettled()
        assertTrue(rig.state.queue.isEmpty())
        rig.stopServiceKeepingQueue()

        assertSavedUnchanged(unusable)
    }

    @Test
    fun saveInANewerFormatIsNeitherRestoredNorOverwritten() {
        val newer = SavedQueue(
            listOf(entry("a", 0)),
            state(length = 1, currentIndex = 0, currentSongId = "a", version = 2),
        )
        seed(newer)

        rig.start()
        awaitConnectedAndSettled()
        assertTrue(rig.state.queue.isEmpty())
        rig.stopServiceKeepingQueue()

        assertSavedUnchanged(newer)
    }

    @Test
    fun restoredQueueThatWasNotChangedIsNotWrittenAgain() {
        val saved = SavedQueues.queue("a", "b", current = "b", positionMs = 3_000)
        seed(saved)

        rig.start()
        awaitRestored()
        rig.stopServiceKeepingQueue()

        assertSavedUnchanged(saved) // same rows and the original savedAt
    }

    private fun seed(queue: SavedQueue) {
        val result = runBlocking { repository.saveQueue(queue) }
        assertTrue("seeding failed: $result", result is AppResult.Success)
    }

    private fun saved(): SavedQueue? = (runBlocking { repository.load() } as AppResult.Success).value

    private fun awaitRestored() = rig.await("queue restored") { it.connection == ConnectionStatus.CONNECTED && it.queue.isNotEmpty() }

    /** Connected, and long enough for a (wrong) restore to have landed. */
    private fun awaitConnectedAndSettled() {
        rig.await("connected") { it.connection == ConnectionStatus.CONNECTED }
        Thread.sleep(1_500)
    }

    /** Waits a moment for a (wrong) final save, then checks the save is exactly [expected]. */
    private fun assertSavedUnchanged(expected: SavedQueue) {
        Thread.sleep(1_500)
        assertEquals(expected, saved())
    }
}
