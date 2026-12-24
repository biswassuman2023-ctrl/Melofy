package com.opentune.app.data.importing

/**
 * Three lists of the same songs' ids: the source as it was ([before]), as it is ([now]), and the
 * playlist here ([here]), which the user may have changed. Each holds a song once.
 */
internal class PlaylistMerge(private val before: List<String>, private val now: List<String>, private val here: List<String>) {
    private val wasThere = before.toHashSet()
    private val isThere = now.toHashSet()
    private val isHere = here.toHashSet()

    /** New there and not here yet. */
    val added: List<String> = now.filter { it !in wasThere && it !in isHere }

    /** Gone there and still here. */
    val gone: List<String> = before.filter { it !in isThere && it in isHere }

    /** Taken out here by the user; never offered again. */
    val takenOut: List<String> = now.filter { it in wasThere && it !in isHere }

    /** Here by the user's hand. */
    val own: List<String> = here.filter { it !in wasThere && it !in isThere }

    val reordered: Boolean = before.filter { it in isThere } != now.filter { it in wasThere }
    val ownOrder: Boolean = here.filter { it in wasThere } != before.filter { it in isHere }

    /** The playlist after taking over [add], without [remove], and in the source's order when [reorder]. The user's own songs stay beside the song they stood after. */
    fun result(add: Set<String>, remove: Set<String>, reorder: Boolean): List<String> {
        val kept = here.filter { it !in remove }
        return (if (reorder) kept.orderedAsThere() else kept).withNew(add)
    }

    /**
     * What to compare with next time: the source as it is, except where the user said no, so that is
     * offered again.
     */
    fun nextBefore(add: Set<String>, remove: Set<String>, reorder: Boolean): List<String> {
        val declined = gone.filter { it !in remove }
        val known = add + takenOut + (now - added.toSet())
        if (reorder || !reordered) return now.filter { it in known } + declined
        // The other order wasn't wanted: the old one stays the measure.
        return before.filter { it in isThere || it in declined }.withNew(known - wasThere)
    }

    private fun List<String>.orderedAsThere(): List<String> {
        val following = LinkedHashMap<String?, MutableList<String>>()
        var anchor: String? = null
        for (song in this) if (song in isThere) anchor = song else following.getOrPut(anchor) { mutableListOf() } += song
        val mine = toHashSet()
        return following[null].orEmpty() + now.filter { it in mine }.flatMap { listOf(it) + following[it].orEmpty() }
    }

    /** Each new song right after the one it follows there, if that is here; else first. */
    private fun List<String>.withNew(add: Set<String>): List<String> {
        if (add.isEmpty()) return this
        val present = toHashSet()
        val after = HashMap<String?, MutableList<String>>()
        var previous: String? = null
        for (song in now) when (song) {
            in add -> after.getOrPut(previous) { mutableListOf() } += song
            in present -> previous = song
        }
        return after[null].orEmpty() + flatMap { listOf(it) + after[it].orEmpty() }
    }
}
