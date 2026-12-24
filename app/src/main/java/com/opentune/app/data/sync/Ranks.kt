package com.opentune.app.data.sync

/**
 * Places in a playlist as texts of `0-9a-z`: between any two there is always another, so a song can
 * be moved without renumbering the rest. Songs stand in the order of (rank, key); two phones that
 * put different songs in the same gap may choose the same rank, and then the key decides on both.
 *
 * A rank never ends in `0`, because nothing would fit between `x` and `x0`.
 */
internal object Ranks {
    private const val DIGITS = "0123456789abcdefghijklmnopqrstuvwxyz"
    private const val WIDTH = 6
    private const val STEP = 1_000L
    private const val ROOM = 2_176_782_336L // 36^6
    private const val LONGEST = 100

    val order: Comparator<Pair<String, String>> = compareBy({ it.first }, { it.second })

    fun isValid(rank: String?): Boolean = !rank.isNullOrEmpty() && rank.length <= 200 && rank.last() != '0' && rank.all { it in DIGITS }

    /**
     * The new ranks that put [keys] in the order they stand in, for as few songs as can be: those
     * of [ranks] that already follow each other are left alone.
     */
    fun settle(keys: List<String>, ranks: Map<String, String>): Map<String, String> {
        val kept = longestRun(keys, ranks)
        val changed = LinkedHashMap<String, String>()
        var before: String? = null
        val waiting = ArrayList<String>()
        fun place(after: String?): Boolean {
            val made = between(before, after, waiting.size) ?: return false
            waiting.forEachIndexed { i, key -> changed[key] = made[i] }
            waiting.clear()
            return true
        }
        keys.forEach { key ->
            val rank = ranks[key]
            when {
                key !in kept || rank == null -> waiting += key
                // Nothing fits between two equal ranks: this one moves too.
                waiting.isNotEmpty() && before == rank -> waiting += key
                else -> {
                    if (!place(rank)) return fresh(keys)
                    before = rank
                }
            }
        }
        return if (place(null)) changed else fresh(keys)
    }

    private fun fresh(keys: List<String>): Map<String, String> = keys.zip(checkNotNull(between(null, null, keys.size))).toMap()

    /** The keys of the longest run already in order. */
    private fun longestRun(keys: List<String>, ranks: Map<String, String>): Set<String> {
        val items = keys.mapNotNull { key -> ranks[key]?.takeIf(::isValid)?.let { it to key } }
        val tails = ArrayList<Int>()
        val previous = IntArray(items.size)
        items.forEachIndexed { i, item ->
            var low = 0
            var high = tails.size
            while (low < high) {
                val middle = (low + high) / 2
                if (order.compare(items[tails[middle]], item) < 0) low = middle + 1 else high = middle
            }
            previous[i] = if (low > 0) tails[low - 1] else -1
            if (low == tails.size) tails += i else tails[low] = i
        }
        val run = HashSet<String>()
        var i = tails.lastOrNull() ?: -1
        while (i >= 0) {
            run += items[i].second
            i = previous[i]
        }
        return run
    }

    /** [count] ranks that rise from [low] to [high], both left out; null when they would grow too long. */
    fun between(low: String?, high: String?, count: Int): List<String>? {
        if (count == 0) return emptyList()
        numbered(low, high, count)?.let { return it }
        val made = arrayOfNulls<String>(count)
        fun fill(from: Int, to: Int, a: String, b: String?) {
            if (from >= to) return
            val middle = (from + to) / 2
            val rank = middle(a, b)
            made[middle] = rank
            fill(from, middle, a, rank)
            fill(middle + 1, to, rank, b)
        }
        fill(0, count, low.orEmpty(), high)
        return made.map { it!! }.takeIf { all -> all.none { it.length > LONGEST } }
    }

    /** At an end of the list ranks are simply counted on, so adding songs one by one keeps them short. */
    private fun numbered(low: String?, high: String?, count: Int): List<String>? {
        val first = when {
            low == null && high == null -> (ROOM - count * STEP) / 2
            high == null -> (number(low!!) ?: return null) + STEP
            low == null -> (number(high) ?: return null) - count * STEP
            else -> return null
        }
        if (first <= 0 || first + count * STEP >= ROOM) return null
        return List(count) { text(first + it * STEP) }
    }

    private fun number(rank: String): Long? = if (rank.length <= WIDTH) null else rank.take(WIDTH).fold(0L) { sum, digit -> sum * 36 + DIGITS.indexOf(digit) }

    private fun text(number: Long): String = number.toString(36).padStart(WIDTH, '0') + "i"

    private fun middle(low: String, high: String?): String {
        val made = StringBuilder()
        var a = low
        var b = high
        while (true) {
            val from = if (a.isEmpty()) 0 else DIGITS.indexOf(a[0])
            val to = if (b == null) 36 else DIGITS.indexOf(b[0])
            when {
                from == to -> {
                    made.append(DIGITS[from])
                    a = a.drop(1)
                    b = b!!.drop(1)
                }
                to - from > 1 -> return made.append(DIGITS[(from + to) / 2]).toString()
                b != null && b.length > 1 -> return made.append(b[0]).toString()
                else -> {
                    made.append(DIGITS[from])
                    a = a.drop(1)
                    b = null
                }
            }
        }
    }
}
