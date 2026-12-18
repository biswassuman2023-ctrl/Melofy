package com.opentune.app.data.discovery

import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.CatalogSearch
import com.opentune.app.domain.model.Discovery
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.model.Song
import com.opentune.app.testing.FakeCatalogRepository
import com.opentune.app.testing.InMemorySongIdentityRepository
import com.opentune.app.testing.MutableClock
import com.opentune.app.testing.SearchFixtures
import java.io.File
import java.time.Instant
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogDiscoveryRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val catalog = FakeCatalogRepository()
    private val clock = MutableClock(Instant.parse("2026-12-18T09:00:00Z"))
    private val file by lazy { File(folder.root, "discover/songs.json") }
    private val kept = ArrayList<List<String>>()

    private fun songs(prefix: String, count: Int): Array<Song> =
        Array(count) { SearchFixtures.song("$prefix$it", "$prefix song $it", "$prefix artist $it", cover = "https://covers/$prefix$it") }

    private fun TestScope.repository() =
        CatalogDiscoveryRepository(catalog, InMemorySongIdentityRepository(), DiscoveryFiles(file), { kept += it }, clock, backgroundScope, dispatcher)

    private fun TestScope.watch(repository: CatalogDiscoveryRepository): () -> Discovery {
        var last: Discovery = Discovery.Loading
        backgroundScope.launch { repository.discovery.collect { last = it } }
        runCurrent()
        return { last }
    }

    private fun answering(search: (String) -> CatalogSearch) {
        catalog.answer = { query -> flowOf(search(query)) }
    }

    @Test
    fun `songs found are shown, saved, and asked for no more once there are enough`() = runTest(dispatcher) {
        answering { SearchFixtures.found(it, *songs(it.take(3), 20)) }
        val now = watch(repository())
        val shown = now() as Discovery.Found
        assertEquals(MOST_PICKED, shown.songs.size)
        assertEquals(2, catalog.searches.size)
        assertTrue(file.isFile)
    }

    @Test
    fun `saved songs come back with no request while they are under a day old`() = runTest(dispatcher) {
        answering { SearchFixtures.found(it, *songs(it.take(3), 20)) }
        watch(repository())
        catalog.searches.clear()
        clock.advance(20.hours)
        val again = watch(repository())
        assertTrue(again() is Discovery.Found)
        assertEquals(emptyList<String>(), catalog.searches)
    }

    @Test
    fun `old saved songs stay on screen while the catalogue can't be reached`() = runTest(dispatcher) {
        answering { SearchFixtures.found(it, *songs(it.take(3), 4)) }
        val first = watch(repository())
        val before = (first() as Discovery.Found).songs.map { it.title }.toSet()
        clock.advance(30.hours)
        answering { SearchFixtures.failed(it, AppError.Network) }
        val offline = watch(repository())
        assertEquals(before, (offline() as Discovery.Found).songs.map { it.title }.toSet())
    }

    @Test
    fun `with nothing saved, no connection says offline after one search, and Try again asks again`() = runTest(dispatcher) {
        answering { SearchFixtures.failed(it, AppError.Network) }
        val repository = repository()
        val now = watch(repository)
        assertEquals(Discovery.Missing(DiscoveryGap.OFFLINE), now())
        assertEquals(1, catalog.searches.size)
        answering { SearchFixtures.found(it, *songs("x", 4)) }
        repository.retry()
        runCurrent()
        assertEquals(4, (now() as Discovery.Found).songs.size)
    }

    @Test
    fun `a source error, no source and nothing found are told apart`() = runTest(dispatcher) {
        answering { SearchFixtures.failed(it, AppError.Unexpected("HTTP 500")) }
        assertEquals(Discovery.Missing(DiscoveryGap.FAILED), watch(repository())())
        answering { SearchFixtures.noSources(it) }
        assertEquals(Discovery.Missing(DiscoveryGap.NO_SOURCE), watch(repository())())
        answering { SearchFixtures.found(it) }
        assertEquals(Discovery.Missing(DiscoveryGap.NOTHING_FOUND), watch(repository())())
    }

    @Test
    fun `a damaged file is ignored and the catalogue is asked`() = runTest(dispatcher) {
        file.parentFile?.mkdirs()
        file.writeText("{not json")
        answering { SearchFixtures.found(it, *songs("y", 2)) }
        assertEquals(2, (watch(repository())() as Discovery.Found).songs.size)
    }

    @Test
    fun `no more than 30 songs are kept, however many the last search brings`() = runTest(dispatcher) {
        answering { SearchFixtures.found(it, *songs(it.take(3), 20)) }
        watch(repository())
        assertEquals(2, catalog.searches.size)
        assertEquals(MOST_KEPT, requireNotNull(file.readPool()).songs.size)
    }

    @Test
    fun `a saved file holding more than 30 shows 30`() = runTest(dispatcher) {
        val many = songs("m", 45).mapNotNull { it.toSaved() }
        file.writePool(SavedPool(fetchedAt = clock.millis(), songs = many))
        watch(repository())
        assertEquals(MOST_KEPT, kept.single().size)
        assertEquals(emptyList<String>(), catalog.searches)
    }

    @Test
    fun `the covers of songs found are kept for offline, and those of saved songs checked once per process`() = runTest(dispatcher) {
        answering { SearchFixtures.found(it, *songs(it.take(3), 4)) }
        val repository = repository()
        watch(repository)
        assertEquals(1, kept.size)
        assertEquals(12, kept.single().size)
        assertTrue(kept.single().all { it.startsWith("https://covers/") })
        kept.clear()
        watch(repository())
        watch(repository())
        assertEquals(2, kept.size) // one per new process (repository), not one per watcher
        kept.clear()
        watch(repository)
        assertEquals(emptyList<List<String>>(), kept)
    }

    @Test
    fun `the order holds for the life of the process`() = runTest(dispatcher) {
        answering { SearchFixtures.found(it, *songs(it.take(3), 20)) }
        val repository = repository()
        val first = watch(repository)()
        assertEquals(first, watch(repository)())
    }
}
