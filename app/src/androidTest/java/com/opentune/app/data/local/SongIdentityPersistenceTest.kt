package com.opentune.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.db.OpenTuneMigrations
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.data.repository.RoomSongIdentityRepository
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SongIdentityPersistenceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var database: OpenTuneDatabase
    private lateinit var repository: RoomSongIdentityRepository

    private val a1 = ProviderRef(ProviderId("alpha"), "1")
    private val a2 = ProviderRef(ProviderId("alpha"), "2")
    private val b1 = ProviderRef(ProviderId("beta"), "1")

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, OpenTuneDatabase::class.java).build()
        repository = RoomSongIdentityRepository(database.songIdentityDao())
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun newRefsGetDistinctUuidSongIds() = runTest {
        val ids = repository.songIdsFor(listOf(a1, a2, b1))

        assertEquals(3, ids.values.toSet().size)
        ids.values.forEach { UUID.fromString(it.value) }
    }

    @Test
    fun sameRefReturnsSameIdOnLaterLookups() = runTest {
        val first = repository.songIdsFor(listOf(a1)).getValue(a1)

        val again = repository.songIdsFor(listOf(b1, a1, a1))

        assertEquals(first, again.getValue(a1))
        assertNotEquals(first, again.getValue(b1))
    }

    @Test
    fun providerAndExternalIdPairIsUnique() = runTest {
        val dao = database.songIdentityDao()
        assertEquals(1L, dao.insert(SongIdentityEntity("song-x", "alpha", "1")))

        val duplicate = dao.insert(SongIdentityEntity("song-y", "alpha", "1"))

        assertEquals(-1L, duplicate)
        assertEquals("song-x", dao.findSongId("alpha", "1"))
    }

    @Test
    fun severalProviderIdsCanMapToOneSong() = runTest {
        val dao = database.songIdentityDao()
        dao.insert(SongIdentityEntity("song-x", "alpha", "1"))
        dao.insert(SongIdentityEntity("song-x", "beta", "9"))

        val refs = dao.findBySongId("song-x").map { it.providerId to it.externalId }.toSet()

        assertEquals(setOf("alpha" to "1", "beta" to "9"), refs)
        assertEquals("song-x", repository.songIdsFor(listOf(b1.copy(externalId = "9"))).values.single().value)
    }

    @Test
    fun mappingsSurviveReopeningTheDatabase() = runTest {
        val name = "identity-persistence-test.db"
        context.deleteDatabase(name)
        val firstDb = fileDatabase(name)
        val original = RoomSongIdentityRepository(firstDb.songIdentityDao()).songIdsFor(listOf(a1, b1))
        firstDb.close()

        val reopened = fileDatabase(name)
        val afterRestart = RoomSongIdentityRepository(reopened.songIdentityDao()).songIdsFor(listOf(b1, a1))
        reopened.close()
        context.deleteDatabase(name)

        assertEquals(original, afterRestart)
    }

    private fun fileDatabase(name: String) =
        Room.databaseBuilder(context, OpenTuneDatabase::class.java, name)
            .addMigrations(*OpenTuneMigrations.ALL)
            .build()
}
