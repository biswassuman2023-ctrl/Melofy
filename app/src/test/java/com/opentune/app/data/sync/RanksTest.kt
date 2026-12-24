package com.opentune.app.data.sync

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RanksTest {

    private fun sorted(ranks: Map<String, String>) = ranks.entries.map { it.value to it.key }.sortedWith(Ranks.order).map { it.second }

    @Test
    fun `any order can be reached by moving few songs`() {
        repeat(40) { seed ->
            val random = Random(seed)
            val keys = (0 until 60).map { "s$it" }.toMutableList()
            val ranks = Ranks.settle(keys, emptyMap()).toMutableMap()
            repeat(150) {
                val moved = random.nextInt(1, 4)
                repeat(moved) { keys.add(random.nextInt(keys.size), keys.removeAt(random.nextInt(keys.size))) }
                val changed = Ranks.settle(keys, ranks)
                assertTrue("seed $seed: ${changed.size} for $moved", changed.size <= moved || changed.size == keys.size)
                ranks += changed
                assertEquals("seed $seed", keys, sorted(ranks))
                assertTrue(ranks.values.all(Ranks::isValid))
            }
        }
    }

    @Test
    fun `songs with the same rank can be parted`() {
        val ranks = mapOf("a" to "5", "b" to "5", "c" to "5", "d" to "6")
        assertEquals(listOf("a", "b", "c", "d"), sorted(ranks))
        val keys = listOf("a", "x", "b", "c", "d")
        assertEquals(keys, sorted(ranks + Ranks.settle(keys, ranks)))
        assertEquals(listOf("c", "b", "a", "d"), sorted(ranks + Ranks.settle(listOf("c", "b", "a", "d"), ranks)))
    }

    @Test
    fun `damaged ranks are replaced`() {
        val ranks = mapOf("a" to "", "b" to "50", "c" to "Ä", "d" to "7")
        val settled = ranks + Ranks.settle(listOf("a", "b", "c", "d"), ranks)
        assertEquals(listOf("a", "b", "c", "d"), sorted(settled))
        assertTrue(settled.values.all(Ranks::isValid))
    }

    @Test
    fun `ranks stay short when songs are added one by one, at either end or always in one gap`() {
        for (at in listOf("end", "start", "gap")) {
            val keys = mutableListOf("first", "last")
            val ranks = Ranks.settle(keys, emptyMap()).toMutableMap()
            repeat(2_000) {
                keys.add(when (at) { "end" -> keys.size; "start" -> 0; else -> 1 }, "n$it")
                ranks += Ranks.settle(keys, ranks)
            }
            assertEquals(keys, sorted(ranks))
            assertTrue("$at: ${ranks.values.maxOf { it.length }}", ranks.values.maxOf { it.length } <= 100)
        }
    }

    @Test
    fun `a long playlist is ranked at once`() {
        val keys = List(10_000) { "s$it" }
        assertEquals(keys, sorted(Ranks.settle(keys, emptyMap())))
    }
}
