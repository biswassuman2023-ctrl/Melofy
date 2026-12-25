package com.opentune.app.ui.feature.search

import androidx.lifecycle.SavedStateHandle
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.CatalogSearch
import com.opentune.app.domain.model.Song
import com.opentune.app.testing.FakeCatalogRepository
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.InMemorySearchHistory
import com.opentune.app.testing.InMemorySearchedSongs
import com.opentune.app.testing.SearchFixtures
import com.opentune.app.testing.SearchFixtures.failed
import com.opentune.app.testing.SearchFixtures.found
import com.opentune.app.testing.SearchFixtures.glasshouse
import com.opentune.app.testing.SearchFixtures.hollow
import com.opentune.app.testing.SearchFixtures.nightBus
import com.opentune.app.testing.SearchFixtures.noSources
import com.opentune.app.testing.SearchFixtures.other
import com.opentune.app.testing.SearchFixtures.song
import com.opentune.app.testing.SearchFixtures.source
import com.opentune.app.testing.SearchFixtures.waiting
import com.opentune.app.ui.light.CoverLightSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val catalog = FakeCatalogRepository()
    private val player = FakePlaybackController()
    private var history = InMemorySearchHistory()
    private val picked = InMemorySearchedSongs()
    private var saved = SavedStateHandle()
    private val coversAsked = mutableListOf<String>()
    private val viewModel by lazy { SearchViewModel(catalog, history, player, saved, CoverLightSource { coversAsked += it; null }, picked) }
    private val told = mutableListOf<SearchMessage>()

    private val stage get() = viewModel.ui.value.stage

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the first visit has no recent searches`() = watching {
        assertEquals(SearchStage.Resting(emptyList()), stage)
    }

    @Test
    fun `recent searches show while nothing is typed, newest first`() {
        history = InMemorySearchHistory("hollow", "night bus")
        watching { assertEquals(SearchStage.Resting(listOf("hollow", "night bus")), stage) }
    }

    @Test
    fun `a song picked from what was found is remembered, and offered again as its name is typed`() = watching {
        catalog.answer = { flowOf(SearchFixtures.found(it, SearchFixtures.nightBus, SearchFixtures.hollow)) }
        viewModel.search("night bus")
        runCurrent()
        viewModel.play(SearchFixtures.hollow)
        runCurrent()
        viewModel.clear()
        runCurrent()
        assertEquals(listOf(SearchFixtures.hollow), (stage as SearchStage.Resting).songs)
        viewModel.onQueryChanged("hol")
        runCurrent()
        assertEquals(listOf(SearchFixtures.hollow), (stage as SearchStage.Typing).songs)
        viewModel.onQueryChanged("ollow")
        runCurrent()
        assertEquals(emptyList<Song>(), (stage as SearchStage.Typing).songs)
        viewModel.clear()
        viewModel.clearRecent()
        runCurrent()
        assertEquals(SearchStage.Resting(emptyList()), stage)
    }

    @Test
    fun `suggestions come once typing pauses, from the second letter`() = watching {
        catalog.suggestions = { listOf("$it home", "$it stop") }
        viewModel.onQueryChanged("n")
        advanceTimeBy(1_000)
        assertEquals(SearchStage.Typing(emptyList()), stage)
        assertTrue(catalog.suggestionsAsked.isEmpty())

        viewModel.onQueryChanged("ni")
        advanceTimeBy(299)
        assertTrue(catalog.suggestionsAsked.isEmpty())
        viewModel.onQueryChanged("nig")
        advanceTimeBy(301)
        assertEquals(listOf("nig"), catalog.suggestionsAsked)
        assertEquals(SearchStage.Typing(listOf("nig home", "nig stop")), stage)
    }

    @Test
    fun `typing alone never searches`() = watching {
        viewModel.onQueryChanged("night bus")
        advanceTimeBy(5_000)
        assertTrue(catalog.searches.isEmpty())
        assertEquals(emptyList<String>(), history.recentSearches.value)
    }

    @Test
    fun `searching shows loading, then the songs, and becomes the newest recent search`() = watching {
        val answers = MutableSharedFlow<CatalogSearch>()
        catalog.answer = { answers }
        viewModel.search(" night bus ")
        runCurrent()
        assertEquals("night bus", viewModel.ui.value.query)
        assertEquals(SearchStage.Loading, stage)
        assertEquals(listOf("night bus"), catalog.searches)
        assertEquals(listOf("night bus"), history.recentSearches.value)

        answers.emit(waiting("night bus"))
        runCurrent()
        assertEquals(SearchStage.Loading, stage)

        answers.emit(found("night bus", nightBus, hollow))
        runCurrent()
        assertEquals(SearchStage.Results(listOf(nightBus, hollow), missing = false), stage)
    }

    @Test
    fun `songs that arrive later go after the ones shown`() = watching {
        val answers = MutableSharedFlow<CatalogSearch>()
        catalog.answer = { answers }
        viewModel.search("glass")
        runCurrent()
        answers.emit(found("glass", hollow, pending = listOf(other)))
        runCurrent()
        // The later source ranks higher, so the repository puts its songs first.
        answers.emit(
            CatalogSearch(
                "glass",
                results = found("glass", glasshouse, nightBus, from = other).results + found("glass", hollow).results,
            ),
        )
        runCurrent()
        assertEquals(SearchStage.Results(listOf(hollow, glasshouse, nightBus), missing = false), stage)
    }

    @Test
    fun `a source that failed while another answered is noted beside the songs`() = watching {
        catalog.answer = { flowOf(found(it, nightBus, failed = listOf(other))) }
        viewModel.search("night")
        runCurrent()
        assertEquals(SearchStage.Results(listOf(nightBus), missing = true), stage)
    }

    @Test
    fun `nothing found says so`() = watching {
        catalog.answer = { flowOf(found(it)) }
        viewModel.search("zzzz")
        runCurrent()
        assertEquals(SearchStage.NoMatch, stage)
    }

    @Test
    fun `no connection and a failing source are told apart`() = watching {
        catalog.answer = { flowOf(failed(it, AppError.Network)) }
        viewModel.search("night")
        runCurrent()
        assertEquals(SearchStage.Failed(FailReason.NETWORK, listOf("Test Music")), stage)

        catalog.answer = { flowOf(failed(it, AppError.Unexpected("HTTP 400"), source, other)) }
        viewModel.search("hollow")
        runCurrent()
        assertEquals(SearchStage.Failed(FailReason.SOURCE, listOf("Test Music", "Other Music")), stage)
    }

    @Test
    fun `a source that failed while another found nothing counts as a failure`() = watching {
        catalog.answer = { flowOf(found(it, failed = listOf(other), error = AppError.Network)) }
        viewModel.search("night")
        runCurrent()
        assertEquals(SearchStage.Failed(FailReason.NETWORK, listOf("Other Music")), stage)
    }

    @Test
    fun `with no source turned on, search says it is off`() = watching {
        catalog.answer = { flowOf(noSources(it)) }
        viewModel.search("night")
        runCurrent()
        assertEquals(SearchStage.SourcesOff, stage)
    }

    @Test
    fun `try again asks every source again`() = watching {
        catalog.answer = { flowOf(failed(it, AppError.Network)) }
        viewModel.search("night")
        runCurrent()
        catalog.answer = { flowOf(found(it, nightBus)) }
        viewModel.retry()
        runCurrent()
        assertEquals(listOf("night", "night"), catalog.searches)
        assertEquals(SearchStage.Results(listOf(nightBus), missing = false), stage)
    }

    @Test
    fun `searching the same words again asks again`() = watching {
        catalog.answer = { flowOf(failed(it, AppError.Network)) }
        viewModel.search("night")
        runCurrent()
        catalog.answer = { flowOf(found(it, nightBus)) }
        viewModel.search("night ")
        runCurrent()
        assertEquals(listOf("night", "night"), catalog.searches)
        assertEquals(SearchStage.Results(listOf(nightBus), missing = false), stage)
    }

    @Test
    fun `coming back to the app keeps what was found without asking again, but not a failure`() = runTest(dispatcher) {
        suspend fun look() {
            val screen = backgroundScope.launch { viewModel.ui.collect { } }
            advanceTimeBy(100)
            screen.cancel()
            advanceTimeBy(60_000)
        }
        catalog.answer = { flowOf(failed(it, AppError.Network)) }
        viewModel.search("night")
        look()
        catalog.answer = { flowOf(found(it, nightBus)) }
        look()
        assertEquals("a failure is asked again", listOf("night", "night"), catalog.searches)
        catalog.answer = { flowOf(failed(it, AppError.Network)) }
        look()
        assertEquals(listOf("night", "night"), catalog.searches)
        assertEquals(SearchStage.Results(listOf(nightBus), missing = false), stage)
        viewModel.search("night")
        look()
        assertEquals("the user asked again", 3, catalog.searches.size)
    }

    @Test
    fun `changing the words after a search goes back to typing, and clearing to the recent searches`() = watching {
        catalog.answer = { flowOf(found(it, nightBus)) }
        viewModel.search("night")
        runCurrent()
        viewModel.onQueryChanged("night b")
        runCurrent()
        assertEquals(SearchStage.Typing(emptyList()), stage)

        viewModel.clear()
        runCurrent()
        assertEquals("", viewModel.ui.value.query)
        assertEquals(SearchStage.Resting(listOf("night")), stage)
    }

    @Test
    fun `blank words are not searched`() = watching {
        viewModel.search("   ")
        runCurrent()
        assertTrue(catalog.searches.isEmpty())
        assertEquals(SearchStage.Resting(emptyList()), stage)
    }

    @Test
    fun `the words and the search outlive the process`() {
        catalog.answer = { flowOf(found(it, nightBus)) }
        saved = SavedStateHandle(mapOf("query" to "night", "searched" to "night"))
        watching {
            assertEquals("night", viewModel.ui.value.query)
            assertEquals(SearchStage.Results(listOf(nightBus), missing = false), stage)
        }
    }

    @Test
    fun `playing a song plays it now and says nothing`() = watching {
        viewModel.play(nightBus)
        runCurrent()
        assertEquals(listOf("playNow bus"), player.commands)
        assertTrue(told.isEmpty())
    }

    @Test
    fun `play next and add to queue say what they did`() = watching {
        viewModel.playNext(nightBus)
        viewModel.addToQueue(hollow)
        runCurrent()
        assertEquals(listOf("playNext [bus]", "addToQueue [hollow]"), player.commands)
        assertEquals(listOf(SearchMessage.PlaysNext("Night Bus Home"), SearchMessage.AddedToQueue("Hollow")), told)
    }

    @Test
    fun `a command the player couldn't take is told`() = watching {
        player.answer = AppResult.Failure(AppError.Unexpected("no service"))
        viewModel.play(nightBus)
        runCurrent()
        assertEquals(listOf(SearchMessage.NotDone("Night Bus Home")), told)
    }

    @Test
    fun `recent searches can be removed one by one or all at once`() {
        history = InMemorySearchHistory("hollow", "night bus", "glass")
        watching {
            viewModel.removeRecent("night bus")
            runCurrent()
            assertEquals(SearchStage.Resting(listOf("hollow", "glass")), stage)
            viewModel.clearRecent()
            runCurrent()
            assertEquals(SearchStage.Resting(emptyList()), stage)
        }
    }

    @Test
    fun `only the top result's cover is loaded for its light, once`() = watching {
        backgroundScope.launch { viewModel.topLight.collect { } }
        val first = song("a", "Lantern", cover = "https://covers.test/a")
        val second = song("b", "Harbour", cover = "https://covers.test/b")
        val results = MutableSharedFlow<CatalogSearch>()
        catalog.answer = { results }
        viewModel.search("lantern")
        runCurrent()
        assertTrue(coversAsked.isEmpty())

        results.emit(found("lantern", first, second))
        runCurrent()
        results.emit(found("lantern", first, second, nightBus))
        runCurrent()
        assertEquals(listOf("https://covers.test/a"), coversAsked)
        assertEquals(null, viewModel.topLight.value)
    }

    @Test
    fun `a top result without a cover asks for no light`() = watching {
        backgroundScope.launch { viewModel.topLight.collect { } }
        catalog.answer = { flowOf(found("night", nightBus)) }
        viewModel.search("night")
        runCurrent()
        assertTrue(coversAsked.isEmpty())
    }

    private fun watching(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        backgroundScope.launch { viewModel.ui.collect { } }
        backgroundScope.launch { viewModel.messages.collect { told += it } }
        runCurrent()
        test()
    }
}
