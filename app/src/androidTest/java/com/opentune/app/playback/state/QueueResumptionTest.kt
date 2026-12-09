package com.opentune.app.playback.state

import android.os.Bundle
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.repository.RoomPlaybackQueueRepository
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.playback.session.ControllerAccessPolicy
import com.opentune.app.playback.session.OpenTuneSessionCallback
import com.opentune.app.playback.session.SessionQueueGate
import com.opentune.app.playback.testing.SavedQueues
import com.opentune.app.playback.testing.SavedQueues.entry
import com.opentune.app.playback.testing.SavedQueues.state
import com.opentune.app.playback.testing.ServiceTestHarness.context
import com.opentune.app.playback.testing.ServiceTestHarness.onMain
import java.time.Clock
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 3G: [QueuePersistence.resumption] on a real (local) ExoPlayer, without the service, and the
 * session callback's wait for the startup restore.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class QueueResumptionTest {

    private lateinit var database: OpenTuneDatabase
    private lateinit var repository: RoomPlaybackQueueRepository
    private lateinit var player: ExoPlayer
    private lateinit var persistence: QueuePersistence
    private val finalScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var restoredOrder: List<String>? = null

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, OpenTuneDatabase::class.java).build()
        repository = RoomPlaybackQueueRepository(database.playbackQueueDao())
        player = onMain { ExoPlayer.Builder(context).build() }
    }

    @After
    fun tearDown() {
        if (::persistence.isInitialized) onMain { persistence.release() }
        onMain { player.release() }
        finalScope.cancel()
        database.close()
    }

    @Test
    fun detailsOnlyResumptionReturnsTheSavedQueueAndLeavesThePlayerAlone() {
        seed(shuffledSave())
        startWithPlaceholder()

        val resumed = onMain { persistence.resumption(isForPlayback = false) }.get(5, TimeUnit.SECONDS)

        assertEquals(listOf("a", "b", "c"), resumed.mediaItems.map { it.mediaId })
        assertEquals(1, resumed.startIndex)
        assertEquals(7_000L, resumed.startPositionMs)
        assertNull("no shuffle order handed over", restoredOrder)
        assertFalse(onMain { player.shuffleModeEnabled })
        assertEquals(Player.REPEAT_MODE_OFF, onMain { player.repeatMode })
        assertEquals(listOf("placeholder"), onMain { (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId } })
        assertEquals(Player.STATE_IDLE, onMain { player.playbackState })
    }

    @Test
    fun resumptionForPlaybackSetsUpShuffleOrderAndModes() {
        seed(shuffledSave())
        startWithPlaceholder()

        val resumed = onMain { persistence.resumption(isForPlayback = true) }.get(5, TimeUnit.SECONDS)

        assertEquals(listOf("a", "b", "c"), resumed.mediaItems.map { it.mediaId })
        assertEquals(SavedQueues.uri("b"), resumed.mediaItems[1].localConfiguration?.uri.toString())
        assertEquals(listOf("b", "c", "a"), restoredOrder)
        assertTrue(onMain { player.shuffleModeEnabled })
        assertEquals(Player.REPEAT_MODE_ALL, onMain { player.repeatMode })
        assertEquals(Player.STATE_IDLE, onMain { player.playbackState })
    }

    @Test
    fun resumptionFailsWhenNothingUsableIsSaved() {
        startWithPlaceholder()

        val failure = runCatching { onMain { persistence.resumption(isForPlayback = true) }.get(5, TimeUnit.SECONDS) }

        assertTrue("got $failure", failure.exceptionOrNull()?.cause is UnsupportedOperationException)
    }

    @Test
    fun startupRestoreOnAnEmptyPlayerLoadsItPausedAndUnprepared() {
        seed(shuffledSave())
        persistence = newPersistence()
        onMain { persistence.start() }
        persistence.restored.get(5, TimeUnit.SECONDS)

        assertEquals(3, onMain { player.mediaItemCount })
        assertEquals(1, onMain { player.currentMediaItemIndex })
        assertEquals(7_000L, onMain { player.currentPosition })
        assertEquals(listOf("b", "c", "a"), restoredOrder)
        assertTrue(onMain { player.shuffleModeEnabled })
        assertEquals(Player.REPEAT_MODE_ALL, onMain { player.repeatMode })
        assertEquals(Player.STATE_IDLE, onMain { player.playbackState })
        assertFalse(onMain { player.playWhenReady })
    }

    @Test
    fun addedSongsWaitForTheStartupRestore() {
        val gate = PendingGate()
        val callback = OpenTuneSessionCallback(ControllerAccessPolicy(Process.myUid(), context.packageName), gate)
        val session = onMain { MediaSession.Builder(context, player).setId("gate-test").setCallback(callback).build() }
        try {
            val item = MediaItem.Builder().setMediaId("a").setUri(SavedQueues.uri("a")).build()
            val added = onMain { callback.onAddMediaItems(session, ownController(), listOf(item)) }

            Thread.sleep(300)
            assertFalse("must wait for the restore", added.isDone)
            gate.restoredFuture.set(Unit)
            assertEquals(listOf(item), added.get(5, TimeUnit.SECONDS))
        } finally {
            onMain { session.release() }
        }
    }

    private fun shuffledSave() = SavedQueue(
        listOf(entry("a", 0, shuffle = 2), entry("b", 1, shuffle = 0), entry("c", 2, shuffle = 1)),
        state(length = 3, currentIndex = 1, currentSongId = "b", positionMs = 7_000, shuffle = true, repeat = SavedRepeatMode.ALL),
    )

    /** Starts with a song already in the player, so the startup restore leaves it alone. */
    private fun startWithPlaceholder() {
        onMain { player.setMediaItem(MediaItem.Builder().setMediaId("placeholder").setUri("opentune://song/placeholder").build()) }
        persistence = newPersistence()
        onMain { persistence.start() }
        persistence.restored.get(5, TimeUnit.SECONDS)
    }

    private fun newPersistence() = QueuePersistence(
        player = player,
        repository = repository,
        restoreShuffleOrder = { restoredOrder = it },
        main = Dispatchers.Main.immediate,
        io = Dispatchers.IO,
        finalScope = finalScope,
        clock = Clock.systemUTC(),
    )

    private fun seed(queue: SavedQueue) {
        assertTrue(runBlocking { repository.saveQueue(queue) } is AppResult.Success)
    }

    private fun ownController(): ControllerInfo = ControllerInfo.createTestOnlyControllerInfo(
        context.packageName, 0, Process.myUid(), 1_011_001, 1, false, Bundle.EMPTY, true,
    )

    private class PendingGate : SessionQueueGate {
        val restoredFuture: SettableFuture<Unit> = SettableFuture.create()
        override val restored: ListenableFuture<*> = restoredFuture
        override fun resumption(isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            SettableFuture.create()
    }
}
