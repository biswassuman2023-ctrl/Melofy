package com.opentune.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.db.OpenTuneMigrations
import com.opentune.app.data.local.entity.PlaybackStateEntity
import com.opentune.app.data.local.entity.QueueItemEntity
import com.opentune.app.data.repository.RoomPlaybackQueueRepository
import com.opentune.app.domain.model.SavedQueue
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.playback.testing.SavedQueues
import com.opentune.app.playback.testing.SavedQueues.entry
import com.opentune.app.playback.testing.SavedQueues.state
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** `queue_item` and `playback_state` through [RoomPlaybackQueueRepository] (3G). */
@RunWith(AndroidJUnit4::class)
class PlaybackQueuePersistenceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var database: OpenTuneDatabase
    private lateinit var repository: RoomPlaybackQueueRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, OpenTuneDatabase::class.java).build()
        repository = RoomPlaybackQueueRepository(database.playbackQueueDao())
    }

    @After
    fun tearDown() = database.close()

    private suspend fun loaded(): SavedQueue? = (repository.load() as AppResult.Success).value

    private fun shuffledQueue() = SavedQueue(
        listOf(entry("a", 0, shuffle = 2), entry("b", 1, shuffle = 0), entry("c", 2, shuffle = 1)),
        state(3, currentIndex = 1, currentSongId = "b", positionMs = 61_500, shuffle = true, repeat = SavedRepeatMode.ALL),
    )

    @Test
    fun nothingSavedLoadsAsNull() = runTest {
        assertNull(loaded())
    }

    @Test
    fun aSavedQueueComesBackExactlyWithOrderIndexPositionShuffleAndRepeat() = runTest {
        val queue = shuffledQueue()
        assertTrue(repository.saveQueue(queue) is AppResult.Success)

        assertEquals(queue, loaded())
    }

    @Test
    fun playlistOrderComesFromPositionsNotInsertOrder() = runTest {
        database.playbackQueueDao().replace(
            listOf(entry("c", 2), entry("a", 0), entry("b", 1)).map { QueueItemEntity(it.position, it.songId, it.songUri, it.title, it.artist, it.album, it.artworkUrl, it.durationMs, it.shufflePosition) },
            PlaybackStateEntity(formatVersion = 1, queueLength = 3, currentIndex = 0, currentSongId = "a", positionMs = 0, shuffleEnabled = false, repeatMode = "OFF", savedAt = 1),
        )
        assertEquals(listOf("a", "b", "c"), loaded()?.entries?.map { it.songId })
    }

    @Test
    fun aNewQueueReplacesEveryOldRow() = runTest {
        repository.saveQueue(SavedQueues.queue("a", "b", "c", "d"))
        repository.saveQueue(SavedQueues.queue("x", "y"))

        assertEquals(listOf("x", "y"), loaded()?.entries?.map { it.songId })
        assertEquals(2, loaded()?.state?.queueLength)
    }

    @Test
    fun aStateSaveChangesOnlyTheStateRow() = runTest {
        repository.saveQueue(SavedQueues.queue("a", "b"))
        val newState = state(2, currentIndex = 1, currentSongId = "b", positionMs = 9_000, repeat = SavedRepeatMode.ONE)

        repository.saveState(newState)

        val saved = loaded()
        assertEquals(listOf("a", "b"), saved?.entries?.map { it.songId })
        assertEquals(newState, saved?.state)
    }

    @Test
    fun anInterruptedReplaceLeavesThePreviousSaveIntact() = runTest {
        val previous = shuffledQueue()
        repository.saveQueue(previous)

        // Two rows at the same position: the insert fails halfway through the transaction.
        val broken = SavedQueue(listOf(entry("x", 0), entry("y", 0)), state(2, 0, "x"))
        val result = repository.saveQueue(broken)

        assertTrue("expected a failure, got $result", result is AppResult.Failure)
        assertEquals(previous, loaded())
    }

    @Test
    fun theStateRowIsAlwaysRowZero() = runTest {
        database.playbackQueueDao().writeState(
            PlaybackStateEntity(id = 7, formatVersion = 1, queueLength = 0, currentIndex = 0, currentSongId = null, positionMs = 0, shuffleEnabled = false, repeatMode = "OFF", savedAt = 1),
        )
        repository.saveState(state(0, 0, null))
        val rows = database.openHelper.readableDatabase.query("SELECT id FROM playback_state").use { cursor ->
            generateSequence { if (cursor.moveToNext()) cursor.getInt(0) else null }.toList()
        }
        assertEquals(listOf(0), rows)
    }

    @Test
    fun anUnknownRepeatNameLoadsAsOff() = runTest {
        repository.saveQueue(SavedQueues.queue("a"))
        database.openHelper.writableDatabase.execSQL("UPDATE playback_state SET repeat_mode = 'SOMETIMES'")

        assertEquals(SavedRepeatMode.OFF, loaded()?.state?.repeatMode)
    }

    @Test
    fun aSavedQueueSurvivesClosingAndReopeningTheDatabase() = runTest {
        val name = "queue-reopen-test.db"
        context.deleteDatabase(name)
        val queue = shuffledQueue()
        Room.databaseBuilder(context, OpenTuneDatabase::class.java, name).addMigrations(*OpenTuneMigrations.ALL).build().run {
            RoomPlaybackQueueRepository(playbackQueueDao()).saveQueue(queue)
            close()
        }

        val reopened = Room.databaseBuilder(context, OpenTuneDatabase::class.java, name).addMigrations(*OpenTuneMigrations.ALL).build()
        try {
            assertEquals(queue, (RoomPlaybackQueueRepository(reopened.playbackQueueDao()).load() as AppResult.Success).value)
        } finally {
            reopened.close()
            context.deleteDatabase(name)
        }
    }
}
