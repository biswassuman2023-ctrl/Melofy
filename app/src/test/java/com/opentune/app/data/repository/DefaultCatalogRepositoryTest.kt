package com.opentune.app.data.repository

import app.cash.turbine.test
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.CatalogSearch
import com.opentune.app.domain.model.CatalogStatus
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SearchType
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.testing.FakeCatalogProvider
import com.opentune.app.testing.FakeSuggestingCatalogProvider
import com.opentune.app.testing.InMemoryProviderSettingsRepository
import com.opentune.app.testing.InMemorySongIdentityRepository
import com.opentune.app.testing.artist
import com.opentune.app.testing.catalogSong
import com.opentune.app.testing.failure
import com.opentune.app.testing.pageOf
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultCatalogRepositoryTest {

    private val identity = InMemorySongIdentityRepository()
    private val alpha = FakeCatalogProvider("alpha", searchResult = pageOf(catalogSong("alpha", "a1")))
    private val beta = FakeCatalogProvider("beta", searchResult = pageOf(catalogSong("beta", "b1")))

    @Test
    fun `no enabled providers gives NO_PROVIDERS`() = runTest {
        val result = repository().search("query").last()

        assertEquals(CatalogStatus.NO_PROVIDERS, result.status)
        assertTrue(result.isComplete)
    }

    @Test
    fun `blank query is EMPTY and does not call providers`() = runTest {
        val result = repository(alpha).search("   ").last()

        assertEquals(CatalogStatus.EMPTY, result.status)
        assertTrue(alpha.searchCalls.isEmpty())
    }

    @Test
    fun `successful providers give SUCCESS in priority order with Melofy song ids`() = runTest {
        val result = repository(beta, alpha).search(" hello ").last()

        assertEquals(CatalogStatus.SUCCESS, result.status)
        assertEquals(listOf("alpha", "beta"), result.providerIds())
        val song = result.results.first().results.songs.single()
        assertEquals("song-1", song.id.value)
        assertEquals("hello", alpha.searchCalls.single().first)
    }

    @Test
    fun `one failing provider gives PARTIAL and degraded health`() = runTest {
        beta.searchResult = failure(AppError.Network)
        val registry = registry(alpha, beta)

        val result = DefaultCatalogRepository(registry, identity).search("q").last()

        assertEquals(CatalogStatus.PARTIAL, result.status)
        assertEquals(AppError.Network, result.failures.single().error)
        val health = registry.providers.first().associate { it.info.id.value to it.health }
        assertEquals(ProviderHealth.Available, health["alpha"])
        assertTrue(health["beta"] is ProviderHealth.Degraded)
    }

    @Test
    fun `all failing providers give FAILED`() = runTest {
        alpha.searchResult = failure()
        beta.searchResult = failure(AppError.NotFound)

        assertEquals(CatalogStatus.FAILED, repository(alpha, beta).search("q").last().status)
    }

    @Test
    fun `providers with no matches give EMPTY`() = runTest {
        alpha.searchResult = pageOf()

        assertEquals(CatalogStatus.EMPTY, repository(alpha).search("q").last().status)
    }

    @Test
    fun `emits loading first then progressive results`() = runTest {
        beta.searchDelay = 2.seconds

        repository(alpha, beta).search("q").test {
            val loading = awaitItem()
            assertEquals(CatalogStatus.LOADING, loading.status)
            assertEquals(setOf(ProviderId("alpha"), ProviderId("beta")), loading.pending)

            val partial = awaitItem()
            assertEquals(CatalogStatus.SUCCESS, partial.status)
            assertEquals(setOf(ProviderId("beta")), partial.pending)

            val done = awaitItem()
            assertTrue(done.isComplete)
            assertEquals(listOf("alpha", "beta"), done.providerIds())
            awaitComplete()
        }
    }

    @Test
    fun `slow provider times out as a network failure`() = runTest {
        beta.searchDelay = 60.seconds

        val result = repository(alpha, beta).search("q").last()

        assertEquals(CatalogStatus.PARTIAL, result.status)
        assertEquals(AppError.Network, result.failures.single().error)
    }

    @Test
    fun `throwing provider becomes an unexpected failure`() = runTest {
        val throwing = object : FakeCatalogProvider("broken") {
            override suspend fun search(query: String, types: Set<SearchType>, limit: Int) = error("boom")
        }

        val result = repository(alpha, throwing).search("q").last()

        assertEquals(CatalogStatus.PARTIAL, result.status)
        assertEquals(AppError.Unexpected("boom"), result.failures.single().error)
    }

    @Test
    fun `only requested types are returned`() = runTest {
        alpha.searchResult = pageOf(catalogSong("alpha", "a1"), artists = listOf(artist("alpha", "x")))

        val results = repository(alpha).search("q", setOf(SearchType.ARTIST)).last().results.single().results

        assertTrue(results.songs.isEmpty())
        assertEquals(1, results.artists.size)
        assertEquals(setOf(SearchType.ARTIST), alpha.searchCalls.single().second)
    }

    @Test
    fun `song ids stay stable when provider order changes`() = runTest {
        val settings = InMemoryProviderSettingsRepository()
        val registry = ProviderRegistry(setOf(alpha, beta), settings)
        val repository = DefaultCatalogRepository(registry, identity)

        val first = repository.search("q").last().songIdsByRef()
        registry.setPriority(ProviderId("beta"), 0)
        val second = repository.search("q").last().songIdsByRef()

        assertEquals(listOf("beta", "alpha"), repository.search("q").last().providerIds())
        assertEquals(first, second)
    }

    @Test
    fun `suggestions merge capable providers in priority order without duplicates`() = runTest {
        val one = FakeSuggestingCatalogProvider("one", AppResult.Success(listOf("Blue", "Blur")))
        val two = FakeSuggestingCatalogProvider("two", AppResult.Success(listOf("blue", "Bloom")))
        val broken = FakeSuggestingCatalogProvider("three", AppResult.Failure(AppError.Network))

        val suggestions = repository(alpha, one, two, broken).searchSuggestions("bl")

        assertEquals(listOf("Blue", "Blur", "Bloom"), suggestions)
        assertTrue(repository(alpha).searchSuggestions("bl").isEmpty())
        assertTrue(repository(one).searchSuggestions(" ").isEmpty())
    }

    private fun registry(vararg providers: CatalogProvider) =
        ProviderRegistry(providers.toSet(), InMemoryProviderSettingsRepository())

    private fun repository(vararg providers: CatalogProvider) =
        DefaultCatalogRepository(registry(*providers), identity)

    private fun CatalogSearch.providerIds() = results.map { it.provider.id.value }

    private fun CatalogSearch.songIdsByRef() =
        results.flatMap { it.results.songs }.associate { it.refs.single() to it.id }
}
