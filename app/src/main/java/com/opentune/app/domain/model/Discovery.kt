package com.opentune.app.domain.model

/**
 * Songs for someone who has played and saved too little for Home to show their own: real songs a
 * catalogue returned, never made up.
 */
sealed interface Discovery {
    /** Nothing saved from before, and the catalogue hasn't answered yet. */
    data object Loading : Discovery

    /** Songs to offer, each with a cover, in the order to show them; at least one. */
    data class Found(val songs: List<Song>) : Discovery {
        init {
            require(songs.isNotEmpty()) { "Found needs at least one song" }
        }
    }

    /** Nothing to offer, and why. */
    data class Missing(val why: DiscoveryGap) : Discovery
}

/** Why there are no songs to discover. */
enum class DiscoveryGap {
    /** Every source failed to connect, and nothing was saved from before. */
    OFFLINE,

    /** A source answered with an error. */
    FAILED,

    /** No source is turned on for search. */
    NO_SOURCE,

    /** The sources answered with nothing usable. */
    NOTHING_FOUND,
}
