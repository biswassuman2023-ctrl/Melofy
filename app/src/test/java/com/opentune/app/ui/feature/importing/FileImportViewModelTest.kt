package com.opentune.app.ui.feature.importing

import androidx.lifecycle.SavedStateHandle
import com.opentune.app.domain.model.FileFilter
import com.opentune.app.domain.model.FileImport
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.FileReading
import com.opentune.app.domain.model.FileSongState
import com.opentune.app.domain.model.FileSongs
import com.opentune.app.domain.model.FileStage
import com.opentune.app.domain.model.FileTrack
import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongChoices
import com.opentune.app.testing.FakePlaylistImports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FileImportViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val imports = FakePlaylistImports()
    private val saved = SavedStateHandle()
    private val song = FoundSong(ProviderRef(ProviderId("test"), "1"), "Hollow", "Idris")
    private val late = FileImport("1", "Late", FileStage.READ, FileSongs(total = 300, waiting = 300))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = FileImportViewModel(imports, saved) { null }.also { model ->
        backgroundScope.launch { model.step.collect { } }
        runCurrent()
    }

    @Test
    fun `one playlist in a file is opened at once, several are listed`() = runTest(dispatcher) {
        val model = viewModel()
        imports.all.value = listOf(late, late.copy(id = "2"), late.copy(id = "3", stage = FileStage.DONE))
        imports.reading = FileReading(FileOutcome.DONE, listOf("1", "2"), skipped = 1)
        model.read(listOf("a", "b"))
        runCurrent()
        val files = model.step.value as FileStep.Files
        assertEquals(listOf("1", "2") to listOf("3"), files.waiting.map { it.id } to files.past.map { it.id })
        assertEquals(1, files.told?.skipped)
        imports.reading = FileReading(FileOutcome.DONE, listOf("2"))
        model.read(listOf("a"))
        runCurrent()
        assertEquals("2", (model.step.value as FileStep.Playlist).import.id)
        assertTrue(model.back())
        runCurrent()
        assertTrue(model.step.value is FileStep.Files)
        assertFalse("nothing is left to go back to", model.back())
    }

    @Test
    fun `the list is loaded a hundred at a time, and starts again with another filter`() = runTest(dispatcher) {
        imports.all.value = listOf(late)
        imports.songs.value = List(300) { FileTrack(it, "Song $it", null, null, FileSongState.WAITING) }
        val model = viewModel()
        model.open("1")
        runCurrent()
        assertEquals(100, (model.step.value as FileStep.Playlist).tracks.size)
        model.more()
        runCurrent()
        assertEquals(200, (model.step.value as FileStep.Playlist).tracks.size)
        model.show(FileFilter.CHECK)
        runCurrent()
        assertEquals("CHECK 100", imports.asked.last())
        imports.all.value = listOf(late.copy(stage = FileStage.DONE))
        runCurrent()
        assertTrue(model.step.value is FileStep.Done)
        assertEquals("a finished one names what isn't in it", "NOT_ADDED 100", imports.asked.last())
    }

    @Test
    fun `a song nothing came up for is searched for at once, one with choices only when asked`() = runTest(dispatcher) {
        imports.all.value = listOf(late.copy(stage = FileStage.LOOKING))
        val missing = FileTrack(0, "Amber", "Mere", null, FileSongState.NOT_FOUND)
        val unsure = FileTrack(1, "Hollow", "Idris", null, FileSongState.CHECK, choices = listOf(song))
        imports.songs.value = listOf(missing, unsure)
        imports.choices = SongChoices(problem = ImportStop.NO_ANSWER)
        val model = viewModel()
        model.open("1")
        model.startChoosing(missing)
        runCurrent()
        assertTrue("search Amber Mere" in imports.asked)
        assertEquals(ImportStop.NO_ANSWER, (model.step.value as FileStep.Choosing).search.problem)
        model.startChoosing(unsure)
        runCurrent()
        assertNull((model.step.value as FileStep.Choosing).search.songs)
        assertEquals(1, imports.asked.count { it.startsWith("search") })
        model.choose("1", 1, song)
        runCurrent()
        assertTrue("choose 1 Hollow" in imports.asked)
        assertTrue("back at the list", model.step.value is FileStep.Playlist)
    }

    @Test
    fun `where the user was outlives the process`() = runTest(dispatcher) {
        imports.all.value = listOf(late)
        viewModel().apply { setRoute(ImportRoute.FILE) }.open("1")
        runCurrent()
        val again = viewModel()
        assertEquals(ImportRoute.FILE, again.route.value)
        assertEquals("1", (again.step.value as FileStep.Playlist).import.id)
    }
}
