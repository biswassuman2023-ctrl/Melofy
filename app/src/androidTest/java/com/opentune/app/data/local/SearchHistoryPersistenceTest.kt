package com.opentune.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.repository.RoomSearchHistoryRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchHistoryPersistenceTest {

    private lateinit var database: OpenTuneDatabase
    private lateinit var repository: RoomSearchHistoryRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, OpenTuneDatabase::class.java).build()
        repository = RoomSearchHistoryRepository(database.searchHistoryDao(), TickingClock())
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun mostRecentSearchComesFirst() = runTest {
        repository.record("first")
        repository.record("second")

        assertEquals(listOf("second", "first"), repository.recentSearches.first())
    }

    @Test
    fun repeatingASearchMovesItToTheTopWithoutDuplicates() = runTest {
        repository.record("Blue")
        repository.record("other")
        repository.record("  blue ")

        assertEquals(listOf("blue", "other"), repository.recentSearches.first())
    }

    @Test
    fun blankQueriesAreIgnored() = runTest {
        repository.record("   ")

        assertTrue(repository.recentSearches.first().isEmpty())
    }

    @Test
    fun onlyTheMostRecentEntriesAreKept() = runTest {
        repeat(RoomSearchHistoryRepository.MAX_ENTRIES + 5) { repository.record("query $it") }

        val recent = repository.recentSearches.first()

        assertEquals(RoomSearchHistoryRepository.MAX_ENTRIES, recent.size)
        assertEquals("query ${RoomSearchHistoryRepository.MAX_ENTRIES + 4}", recent.first())
    }

    @Test
    fun removeAndClearDeleteEntries() = runTest {
        repository.record("one")
        repository.record("two")

        repository.remove("ONE")
        assertEquals(listOf("two"), repository.recentSearches.first())

        repository.clear()
        assertTrue(repository.recentSearches.first().isEmpty())
    }

    /** Advances one millisecond per call so ordering is deterministic. */
    private class TickingClock : Clock() {
        private var millis = 0L
        override fun millis(): Long = ++millis
        override fun instant(): Instant = Instant.ofEpochMilli(millis())
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
    }
}
