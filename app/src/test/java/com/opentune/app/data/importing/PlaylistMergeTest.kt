package com.opentune.app.data.importing

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Letters stand for songs: the source before, the source now, and the playlist here. */
class PlaylistMergeTest {

    private fun merge(before: String, now: String, here: String = before) = PlaylistMerge(before.songs(), now.songs(), here.songs())
    private fun String.songs() = map { "$it" }
    private fun PlaylistMerge.all(add: Boolean = true, remove: Boolean = true, reorder: Boolean = true) =
        result(if (add) added.toSet() else emptySet(), if (remove) gone.toSet() else emptySet(), reorder).joinToString("")
    private fun PlaylistMerge.next(add: Boolean = true, remove: Boolean = true, reorder: Boolean = true) =
        nextBefore(if (add) added.toSet() else emptySet(), if (remove) gone.toSet() else emptySet(), reorder).joinToString("")

    @Test
    fun `new songs go where they stand there`() {
        assertEquals("xabycz", merge("abc", "xabycz").all())
        assertEquals("abcxyz", merge("abc", "abcxyz").all())
        assertEquals("beside the user's own song", "abcxM", merge("abc", "abcx", "abcM").all())
        assertEquals("xy", merge("", "xy").all())
    }

    @Test
    fun `nothing is removed or reordered unless it is wanted`() {
        val merge = merge("abcd", "dbax")
        assertEquals(listOf("c"), merge.gone)
        assertTrue(merge.reordered)
        assertEquals("axbcd", merge.all(remove = false, reorder = false))
        assertEquals("abcd", merge.all(add = false, remove = false, reorder = false))
        assertEquals("abd", merge.all(add = false, reorder = false))
    }

    @Test
    fun `what the user added stays and what they took out stays out`() {
        // M and N are the user's; b was taken out here.
        val merge = merge("abcd", "dcbax", "MacNd")
        assertEquals(listOf("M", "N"), merge.own)
        assertEquals(listOf("b"), merge.takenOut)
        assertEquals("the order moves, M stays first and N after c", "MdcNax", merge.all())
        assertFalse("b" in merge.added)
    }

    @Test
    fun `an order of the user's own is noticed`() {
        assertTrue(merge("abcd", "abcd", "badc").ownOrder)
        assertFalse(merge("abcd", "abcd", "aMcd").ownOrder)
        assertFalse(merge("abcd", "abcd", "badc").reordered)
    }

    @Test
    fun `a song added here that the source adds later isn't doubled`() {
        val merge = merge("ab", "abc", "acb")
        assertEquals(emptyList<String>(), merge.added)
        assertEquals("acb", merge.all(reorder = false))
    }

    @Test
    fun `what was declined is offered again, what was taken over isn't`() {
        val merge = merge("abc", "cax")
        assertEquals("cax", merge.next())
        assertEquals("x wasn't wanted", "ca", merge.next(add = false))
        assertEquals("b wasn't removed", "caxb", merge.next(remove = false))
        val order = merge("abc", "acbx")
        assertTrue(PlaylistMerge(order.next(reorder = false).songs(), "acbx".songs(), "abcx".songs()).reordered)
        assertFalse(PlaylistMerge(order.next().songs(), "acbx".songs(), "acbx".songs()).reordered)
    }

    @Test
    fun `whatever is chosen, own songs stay, nothing doubles and a second look finds only what was declined`() {
        val random = Random(6)
        repeat(4_000) {
            fun pick(from: String) = from.toList().shuffled(random).take(random.nextInt(from.length + 1)).joinToString("")
            val before = pick("abcdefgh")
            val now = pick("abcdefghwxyz")
            val here = pick("abcdefghMNxy")
            val merge = merge(before, now, here)
            val (add, remove, reorder) = List(3) { random.nextBoolean() }
            val result = merge.all(add, remove, reorder)
            val case = "$before → $now, here $here, $add $remove $reorder gave $result"
            assertEquals(case, result.length, result.toSet().size)
            assertTrue(case, merge.own.all { it in result.songs() })
            assertTrue(case, merge.takenOut.none { it in result.songs() })
            if (!reorder) assertEquals("$case: what stays keeps its order", here.filter { it in result }, result.filter { it in here })
            else assertEquals("$case: the source's order", now.filter { it in result && it in here }, result.filter { it in now && it in here })
            val again = PlaylistMerge(merge.next(add, remove, reorder).songs(), now.songs(), result.songs())
            assertEquals(case, if (add) emptyList() else merge.added, again.added)
            assertEquals(case, if (remove) emptyList() else merge.gone, again.gone)
            if (reorder) assertFalse(case, again.reordered)
        }
    }
}
