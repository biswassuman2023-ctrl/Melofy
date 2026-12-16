package com.opentune.app.data.repository

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.dao.LyricsDao
import com.opentune.app.data.local.dao.SongIdentityDao
import com.opentune.app.data.local.entity.LyricsEntity
import com.opentune.app.data.local.entity.LyricsOffsetEntity
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.LyricsCredit
import com.opentune.app.domain.model.LyricsRequest
import com.opentune.app.domain.model.LyricsResult
import com.opentune.app.domain.model.LyricsTiming
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.LyricsProviderSettingsRepository
import com.opentune.app.domain.repository.ProviderSettingsRepository
import com.opentune.app.provider.api.LyricsAnswer
import com.opentune.app.provider.api.LyricsDocument
import com.opentune.app.provider.api.LyricsFormat
import com.opentune.app.provider.registry.LyricsProviderRegistry
import com.opentune.app.testing.InMemoryProviderSettingsRepository
import com.opentune.app.testing.MutableClock
import com.opentune.app.testing.ScriptedLyricsProvider
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultLyricsRepositoryTest {
    private val clock = MutableClock()
    private val first = ScriptedLyricsProvider("first", rank = 1)
    private val second = ScriptedLyricsProvider("second", rank = 2)
    private val dao = FakeLyricsDao()
    private val settings = object : LyricsProviderSettingsRepository, ProviderSettingsRepository by InMemoryProviderSettingsRepository() {}
    private val registry = LyricsProviderRegistry(setOf(second, first), settings)
    private val request = LyricsRequest(SongId("bus"), "Night Bus Home", "Low Signal", null, 4.minutes)

    private fun TestScope.repository() =
        DefaultLyricsRepository(registry, dao, FakeIdentities(), clock, StandardTestDispatcher(testScheduler))

    @Test
    fun `timed words end the search, and are kept`() = runTest {
        first.answer = words(LyricsFormat.LRC, TIMED_WORDS)
        val repository = repository()
        assertNull("nothing is known before asking", repository.saved(request))
        val found = (repository.find(request) as LyricsResult.Found).lyrics
        assertEquals(LyricsTiming.WORDS, found.timing)
        assertEquals("First", found.sourceName)
        assertEquals("Ada", found.credit.contributor)
        assertTrue(second.asked.isEmpty())
        assertEquals("the song's own refs are given", setOf(ProviderRef(ProviderId("youtube"), "abc")), first.asked.single().second)

        assertEquals(LyricsResult.Found(found), repository.saved(request))
        repository.find(request)
        assertEquals("and no one is asked again", 1, first.asked.size)
    }

    @Test
    fun `the best-timed answer wins, and the first of equals`() = runTest {
        first.answer = words(LyricsFormat.PLAIN, "one")
        second.answer = words(LyricsFormat.LRC, TIMED_LINE)
        assertEquals("Second", (repository().find(request) as LyricsResult.Found).lyrics.sourceName)
        dao.rows.clear()
        first.answer = words(LyricsFormat.LRC, TIMED_LINE)
        assertEquals("First", (repository().find(request) as LyricsResult.Found).lyrics.sourceName)
    }

    @Test
    fun `a document that can't be read gives way to the next one`() = runTest {
        val documents = listOf(LyricsDocument(LyricsFormat.LYRICSFILE, "not: [yaml"), LyricsDocument(LyricsFormat.LRC, TIMED_LINE))
        first.answer = AppResult.Success(LyricsAnswer.Words(documents, LyricsCredit()))
        assertEquals(LyricsTiming.LINES, (repository().find(request) as LyricsResult.Found).lyrics.timing)
        assertEquals("LRC", dao.rows.single { it.providerId == "first" }.format)
    }

    @Test
    fun `not having it is remembered for a week`() = runTest {
        val repository = repository()
        assertEquals(LyricsResult.NotFound, repository.find(request))
        clock.advance(6.days)
        assertEquals(LyricsResult.NotFound, repository.saved(request))
        clock.advance(2.days)
        assertNull(repository.saved(request))
        repository.find(request)
        assertEquals(2, first.asked.size)
    }

    @Test
    fun `a source that can't be reached is never remembered as not having it`() = runTest {
        first.answer = AppResult.Failure(AppError.Network)
        val repository = repository()
        assertEquals(LyricsResult.Unreachable, repository.find(request))
        assertNull(repository.saved(request))
        assertEquals(listOf("second"), dao.rows.map { it.providerId })
        assertTrue(registry.sources.first().first().use.health is ProviderHealth.Degraded)
    }

    @Test
    fun `a source that throws is like one that can't be reached`() = runTest {
        first.onFind = { error("broken") }
        assertEquals(LyricsResult.Unreachable, repository().find(request))
    }

    @Test
    fun `a song of unknown length is asked about again`() = runTest {
        repository().find(request.copy(duration = null))
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `asking ends in time, with what was found by then`() = runTest {
        first.answer = words(LyricsFormat.LRC, TIMED_LINE)
        second.onFind = { awaitCancellation() }
        assertTrue(repository().find(request) is LyricsResult.Found)
        assertEquals(DefaultLyricsRepository.BUDGET.inWholeMilliseconds, currentTime)
    }

    @Test
    fun `old words are asked for again, but stay while nobody can be reached`() = runTest {
        first.answer = words(LyricsFormat.LRC, TIMED_WORDS)
        val repository = repository()
        repository.find(request)
        clock.advance(31.days)
        assertNull(repository.saved(request))
        first.answer = AppResult.Failure(AppError.Network)
        second.answer = AppResult.Failure(AppError.Network)
        assertTrue(repository.find(request) is LyricsResult.Found)
        first.answer = AppResult.Failure(AppError.NotFound)
        second.answer = AppResult.Failure(AppError.NotFound)
        assertEquals("removed at the source, removed here", LyricsResult.NotFound, repository.find(request))
    }

    @Test
    fun `a source switched off is neither asked nor shown`() = runTest {
        first.answer = words(LyricsFormat.LRC, TIMED_WORDS)
        val repository = repository()
        repository.find(request)
        registry.setEnabled(first.id, false)
        assertEquals(LyricsResult.NotFound, repository.find(request))
        assertEquals(1, first.asked.size)
        registry.setEnabled(second.id, false)
        assertEquals("with none left nothing is sent", LyricsResult.NotFound, repository.find(request))
        assertEquals(1, second.asked.size)
    }

    @Test
    fun `an instrumental is told from a missing song`() = runTest {
        second.answer = AppResult.Success(LyricsAnswer.Instrumental)
        val repository = repository()
        assertEquals(LyricsResult.Instrumental, repository.find(request))
        assertEquals(LyricsResult.Instrumental, repository.saved(request))
    }

    private fun words(format: LyricsFormat, text: String) =
        AppResult.Success(LyricsAnswer.Words(listOf(LyricsDocument(format, text)), LyricsCredit("https://example.com", "Ada")))

    private class FakeLyricsDao : LyricsDao() {
        val rows = mutableListOf<LyricsEntity>()

        override suspend fun forSong(songId: String) = rows.filter { it.songId == songId }

        override suspend fun upsert(lyrics: LyricsEntity) {
            rows.removeAll { it.songId == lyrics.songId && it.providerId == lyrics.providerId }
            rows += lyrics
        }

        override suspend fun trim(keep: Int) = Unit
        override fun songsWithWords(): Flow<Int> = flowOf(0)
        override fun offset(songId: String, providerId: String): Flow<Long?> = flowOf(null)
        override suspend fun saveOffset(offset: LyricsOffsetEntity) = Unit
        override suspend fun deleteOffset(songId: String, providerId: String) = Unit
        override suspend fun deleteLyrics() = rows.clear()
        override suspend fun deleteOffsets() = Unit
    }

    private class FakeIdentities : SongIdentityDao() {
        override suspend fun findSongId(providerId: String, externalId: String): String? = null
        override suspend fun findBySongId(songId: String) = listOf(SongIdentityEntity(songId, "youtube", "abc"))
        override suspend fun insert(entity: SongIdentityEntity): Long = 1
    }

    private companion object {
        const val TIMED_LINE = "[00:01.00]one"
        const val TIMED_WORDS = "[00:01.00]<00:01.00>one <00:01.50>two"
    }
}
