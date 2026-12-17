package com.opentune.app.ui.feature.settings

import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.domain.model.ImportWork
import com.opentune.app.testing.FakeLibraryFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryFilesViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val files = FakeLibraryFiles()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `each file is handled once and what came of it is told until the next`() = runTest(dispatcher) {
        val viewModel = LibraryFilesViewModel(files, files)
        backgroundScope.launch { viewModel.ui.collect { } }
        viewModel.saveCopy("a")
        viewModel.saveCopy("b")
        runCurrent()
        assertEquals("a second press meanwhile does nothing", listOf("save a"), files.asked)
        assertEquals(FileTask.SAVE_COPY to FileOutcome.DONE, viewModel.ui.value.told)
        files.outcome = FileOutcome.NOT_THIS_KIND
        viewModel.readSpotify("c")
        runCurrent()
        assertEquals(FileTask.SPOTIFY to FileOutcome.NOT_THIS_KIND, viewModel.ui.value.told)
        viewModel.addCopy("d")
        assertNull(viewModel.ui.value.told.takeIf { viewModel.ui.value.busy })
        runCurrent()
        viewModel.start("1")
        viewModel.stop()
        viewModel.lookAgain("1")
        viewModel.discard("1")
        files.work.value = ImportWork(stopped = ImportStop.NO_ANSWER)
        runCurrent()
        assertTrue(files.asked.containsAll(listOf("read c", "bring d", "start 1", "stop", "again 1", "discard 1")))
        assertEquals(ImportStop.NO_ANSWER, viewModel.ui.value.work.stopped)
    }
}
