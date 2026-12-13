package com.opentune.app.ui.light

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CoverLightsTest {
    private val asked = mutableListOf<String>()
    private val source = CoverLightSource { url ->
        asked += url
        null
    }

    @Test
    fun `the first cover is loaded at once`() = runTest {
        follow(MutableStateFlow("one"))
        runCurrent()
        assertEquals(listOf("one"), asked)
    }

    @Test
    fun `a new cover waits a moment`() = runTest {
        val current = MutableStateFlow<String?>("one")
        follow(current)
        runCurrent()
        current.value = "two"
        advanceTimeBy(249)
        assertEquals(listOf("one"), asked)
        advanceTimeBy(2)
        assertEquals(listOf("one", "two"), asked)
    }

    @Test
    fun `covers skipped past quickly are never loaded`() = runTest {
        val current = MutableStateFlow<String?>("one")
        follow(current)
        runCurrent()
        listOf("two", "three", "four").forEach {
            current.value = it
            advanceTimeBy(100)
        }
        advanceTimeBy(300)
        assertEquals(listOf("one", "four"), asked)
    }

    @Test
    fun `a slow cover is dropped when the song changes`() = runTest {
        val finished = mutableListOf<String>()
        val current = MutableStateFlow<String?>("slow")
        follow(current) { url ->
            if (url == "slow") delay(10_000)
            finished += url
            null
        }
        runCurrent()
        current.value = "next"
        advanceTimeBy(20_000)
        assertEquals(listOf("next"), finished)
    }

    @Test
    fun `no song means no light, and nothing is loaded`() = runTest {
        val lights = follow(MutableStateFlow(null))
        runCurrent()
        assertEquals(listOf<CoverLight?>(null), lights)
        assertEquals(emptyList<String>(), asked)
    }

    private fun TestScope.follow(covers: Flow<String?>, from: CoverLightSource = source): List<CoverLight?> =
        mutableListOf<CoverLight?>().also { lights ->
            backgroundScope.launch { covers.coverLights(from).toList(lights) }
        }
}
