package com.opentune.app.domain.model

/**
 * What is different at the place a playlist was copied from, against what stood there at the last
 * import or check. The playlist here is a copy: nothing changes until the user has seen this and
 * chosen ([PlaylistChoice]), and nothing here is ever sent back.
 */
data class PlaylistChanges(
    /** Which check this was, for `PlaylistRefreshRepository.apply`. */
    val token: String,
    /** The place's name, "YouTube Music". */
    val source: String,
    /** Songs new there that aren't in the playlist here; the first [NAMED] by name. */
    val added: List<LinkTrack> = emptyList(),
    val addedCount: Int = added.size,
    /** Songs that aren't there any more, but are here. */
    val gone: List<LinkTrack> = emptyList(),
    val goneCount: Int = gone.size,
    /** The songs both have stand in another order there than before. */
    val reordered: Boolean = false,
    /** The user has put the playlist here in an order of their own. */
    val ownOrder: Boolean = false,
    /** Songs the user added here; they always stay. */
    val ownSongs: Int = 0,
    /** Songs the user took out here; they stay out. */
    val takenOut: Int = 0,
    /** Songs still listed there, but that can't be played there any more; they stay here. */
    val unavailable: Int = 0,
    /** The place has more songs than Melofy reads, so none is called gone. */
    val cutShort: Boolean = false,
) {
    val isEmpty: Boolean get() = addedCount == 0 && goneCount == 0 && !reordered

    companion object {
        const val NAMED = 50
    }
}

/** What of the changes to take over. Only new songs are ticked to begin with. */
data class PlaylistChoice(val add: Boolean = true, val remove: Boolean = false, val reorder: Boolean = false)

sealed interface PlaylistCheck {
    data class Found(val changes: PlaylistChanges) : PlaylistCheck
    data class Cannot(val why: CannotCheck) : PlaylistCheck
}

/** Why a playlist cannot currently be checked. */
enum class CannotCheck {
    /** Made here, or its import was forgotten, so there is nothing to compare with. */
    NOT_IMPORTED,

    /** From Spotify's file, and no newer file with this playlist is waiting. */
    NEEDS_NEWER_FILE,

    /** A newer file is there, but its songs haven't all been looked for. */
    NEW_FILE_WAITS,
    NO_SOURCE,

    /** Private or deleted meanwhile. */
    NOT_THERE,
    OFFLINE,
    SOURCE_ERROR,
}
