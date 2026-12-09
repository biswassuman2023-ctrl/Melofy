package com.opentune.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.data.repository.RoomSongMatchRepository
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SongMatch
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SongMatchPersistenceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var database: OpenTuneDatabase
    private lateinit var repository: RoomSongMatchRepository

    private val song = SongId("song-1")
    private val own = ProviderRef(ProviderId("youtube"), "abc")
    private val b1 = ProviderRef(ProviderId("beta"), "b1")
    private val b2 = ProviderRef(ProviderId("beta"), "b2")
    private val g1 = ProviderRef(ProviderId("gamma"), "g1")
    private val at = Instant.parse("2026-12-09T10:00:00Z")

    @Before
    fun setUp() = runTest {
        database = Room.inMemoryDatabaseBuilder(context, OpenTuneDatabase::class.java).build()
        database.songIdentityDao().insert(SongIdentityEntity(song.value, own.providerId.value, own.externalId))
        repository = RoomSongMatchRepository(database.songMatchDao())
    }

    @After
    fun tearDown() = database.close()

    private fun match(ref: ProviderRef, confidence: Double = 0.9, version: Int = 1) =
        SongMatch(song, ref, confidence, version, at)

    @Test
    fun savedMatchesComeBackHighestConfidenceFirstWithEveryField() = runTest {
        assertTrue(repository.save(match(b1, 0.88)))
        assertTrue(repository.save(match(g1, 0.97)))

        assertEquals(listOf(match(g1, 0.97), match(b1, 0.88)), repository.matchesFor(song, 1))
    }

    @Test
    fun aNewMatchOnTheSameProviderReplacesTheOldOne() = runTest {
        repository.save(match(b1, 0.88))
        repository.save(match(b2, 0.91))

        assertEquals(listOf(match(b2, 0.91)), repository.matchesFor(song, 1))
    }

    @Test
    fun aMatchForAnUnknownSongIsRefused() = runTest {
        assertFalse(repository.save(SongMatch(SongId("nobody"), b1, 0.9, 1, at)))
        assertTrue(repository.matchesFor(SongId("nobody"), 1).isEmpty())
    }

    @Test
    fun aMatchToOneOfTheSongsOwnRefsIsRefused() = runTest {
        assertFalse(repository.save(match(own)))
        assertTrue(repository.matchesFor(song, 1).isEmpty())
    }

    @Test
    fun matchesAreReadOnlyForTheAskedMatcherVersion() = runTest {
        repository.save(match(b1, version = 1))
        repository.save(match(g1, version = 2))

        assertEquals(listOf(b1), repository.matchesFor(song, 1).map { it.ref })
        assertEquals(listOf(g1), repository.matchesFor(song, 2).map { it.ref })
    }

    @Test
    fun removeDropsOnlyThatMatchAndNeverTouchesIdentity() = runTest {
        repository.save(match(b1))
        repository.save(match(g1))

        repository.remove(song, b1)
        repository.remove(song, b2) // not stored: no effect

        assertEquals(listOf(g1), repository.matchesFor(song, 1).map { it.ref })
        assertEquals(
            listOf(SongIdentityEntity(song.value, own.providerId.value, own.externalId)),
            database.songIdentityDao().findBySongId(song.value),
        )
    }
}
