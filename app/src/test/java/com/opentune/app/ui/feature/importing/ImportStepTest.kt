package com.opentune.app.ui.feature.importing

import com.opentune.app.domain.model.LinkImport
import com.opentune.app.domain.model.LinkProblem
import com.opentune.app.domain.model.LinkSongs
import com.opentune.app.domain.model.LinkStage
import com.opentune.app.domain.model.LinkTask
import com.opentune.app.domain.model.LinkWork
import org.junit.Assert.assertEquals
import org.junit.Test

class ImportStepTest {

    private val songs = LinkSongs(read = 3, available = 2, unavailable = 1, repeats = 0, told = 3, cutShort = false)
    private fun import(id: String, stage: LinkStage) = LinkImport(id, "YouTube Music", "Late $id", null, null, stage, songs)
    private val old = import("old", LinkStage.DONE)
    private val open = import("open", LinkStage.READY)

    @Test
    fun `without anything started it asks for a link and names what came before`() {
        assertEquals(ImportStep.Link(null, listOf(old)), importStep(listOf(old), LinkWork(), null))
    }

    @Test
    fun `opening and what was wrong with a link come before an older unfinished playlist`() {
        assertEquals(ImportStep.Opening, importStep(listOf(open, old), LinkWork(LinkTask.OPENING), null))
        val wrong = LinkWork(problem = LinkProblem.NOT_THERE, during = LinkTask.OPENING)
        assertEquals(ImportStep.Link(LinkProblem.NOT_THERE, listOf(old)), importStep(listOf(open, old), wrong, null))
    }

    @Test
    fun `an unfinished playlist is shown with what stopped it`() {
        val stopped = LinkWork(problem = LinkProblem.OFFLINE, during = LinkTask.READING)
        assertEquals(ImportStep.Preview(open, stopped), importStep(listOf(open, old), stopped, null))
    }

    @Test
    fun `what was just saved, or was chosen, is shown as done`() {
        assertEquals(ImportStep.Done(old), importStep(listOf(open, old), LinkWork(finished = "old"), null))
        assertEquals(ImportStep.Done(old), importStep(listOf(old), LinkWork(), chosen = "old"))
        assertEquals("gone meanwhile", ImportStep.Link(), importStep(emptyList(), LinkWork(), chosen = "old"))
    }

    @Test
    fun `the numbers add up`() {
        val partly = LinkSongs(read = 512, available = 500, unavailable = 8, repeats = 4, told = 800, cutShort = true)
        assertEquals(800, partly.total)
        assertEquals("not known until every page was read", 0, partly.hidden)
        val whole = partly.copy(read = 797, cutShort = false)
        assertEquals(3, whole.hidden)
        assertEquals("the source may count wrong", 797, whole.copy(told = 700).total)
        assertEquals(0, whole.copy(told = null).hidden)
    }
}
