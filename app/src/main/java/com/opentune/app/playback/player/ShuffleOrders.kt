package com.opentune.app.playback.player

import kotlin.random.Random

/** Shuffle orders (playlist indices in playing order) for D-3F-4. Pure; unit-tested. */
object ShuffleOrders {

    /** [current] first, then every other index of a [size]-item playlist in random order. */
    fun currentFirst(size: Int, current: Int, random: Random): IntArray {
        require(size >= 0) { "size must not be negative" }
        if (size == 0) return IntArray(0)
        require(current in 0 until size) { "current $current out of 0 until $size" }
        val rest = (0 until size).filter { it != current }.shuffled(random)
        return (listOf(current) + rest).toIntArray()
    }

    /** [order] with [current] moved to the front; the others keep their relative order. */
    fun moveToFront(order: IntArray, current: Int): IntArray {
        require(current in order) { "current $current not in the order" }
        return (listOf(current) + order.filter { it != current }).toIntArray()
    }

    /**
     * Carries a shuffled order across a playlist change by song id: [previous] is the shuffled
     * order before (ids), [ids] the playlist after. Returns the new order (indices into [ids]):
     * songs still there keep their relative order, and the [added] songs (ids not in [previous])
     * are appended for [afterPlaylistChange] to place. Needed because Media3 keeps the shuffle
     * order's indices unchanged when items move, which would reshuffle the songs themselves.
     */
    fun carryOver(previous: List<String>, ids: List<String>): CarriedOrder {
        val indexOf = ids.withIndex().associate { (index, id) -> id to index }
        val kept = previous.mapNotNull { indexOf[it] }.distinct()
        val added = ids.indices.filter { it !in kept.toSet() }
        return CarriedOrder((kept + added).toIntArray(), added.toSet())
    }

    class CarriedOrder(val order: IntArray, val added: Set<Int>)

    /**
     * The saved shuffled order [saved] (song ids) as indices into the playlist [ids], or null
     * unless [saved] holds exactly the playlist's songs, each once (3G restore).
     */
    fun restoredOrder(saved: List<String>, ids: List<String>): IntArray? {
        if (saved.size != ids.size || saved.toSet().size != saved.size || saved.toSet() != ids.toSet()) return null
        val indexOf = ids.withIndex().associate { (index, id) -> id to index }
        return saved.map { indexOf.getValue(it) }.toIntArray()
    }

    /**
     * [order] after a playlist change, with the songs that were just added ([added]) moved to
     * random places **after** [current], so none lands among the songs already played in this
     * shuffled pass. With [currentFirst], [current] is also moved to the front. Every other song
     * keeps its relative order. [current] itself is never treated as added.
     */
    fun afterPlaylistChange(
        order: IntArray,
        current: Int,
        added: Set<Int>,
        currentFirst: Boolean,
        random: Random,
    ): IntArray {
        require(current in order) { "current $current not in the order" }
        val kept = order.filter { it == current || it !in added }
        val base = if (currentFirst) listOf(current) + kept.filter { it != current } else kept
        val result = base.toMutableList()
        order.filter { it != current && it in added }.shuffled(random).forEach { index ->
            val firstUpcoming = result.indexOf(current) + 1
            result.add(random.nextInt(firstUpcoming, result.size + 1), index)
        }
        return result.toIntArray()
    }
}
