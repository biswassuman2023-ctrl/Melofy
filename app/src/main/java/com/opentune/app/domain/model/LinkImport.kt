package com.opentune.app.domain.model

/**
 * A playlist copied from its link on a music source, from the first page read until the user forgets
 * it. It is a copy made once: what changes at the source later doesn't come here. The songs
 * themselves stay in the database; this holds only what a screen shows of them.
 */
data class LinkImport(
    val id: String,
    /** The source's name, "YouTube Music". */
    val source: String,
    val name: String,
    /** Who made it, when the source says so. */
    val owner: String?,
    val artworkUrl: String?,
    val stage: LinkStage,
    val songs: LinkSongs,
    /** The first few songs, to recognise the playlist by. */
    val first: List<LinkTrack> = emptyList(),
    /** Songs the source names but can't play, up to [NAMED]. */
    val missing: List<LinkTrack> = emptyList(),
    /** The playlist made from it; null before that, and once the user has deleted it. */
    val playlist: PlaylistId? = null,
    /** A playlist already in the library that came from the same link. */
    val earlier: String? = null,
) {
    companion object {
        /** YouTube's own limit for one playlist. */
        const val MOST_SONGS = 5_000
        const val FIRST = 12
        const val NAMED = 50
    }
}

enum class LinkStage {
    /** Pages are still missing. */
    READING,

    /** Read as far as it goes; the user decides. */
    READY,

    /** The playlist was made. */
    DONE,
}

data class LinkSongs(
    /** Songs read so far. */
    val read: Int,
    /** Songs that can be played, each once: what the playlist gets. */
    val available: Int,
    /** Songs the source lists but can't play. */
    val unavailable: Int,
    /** Songs that stand in the playlist again. A Melofy playlist holds a song once. */
    val repeats: Int,
    /** How many the source says there are; null when it doesn't say. */
    val told: Int?,
    /** Whether pages after these were never read. */
    val cutShort: Boolean,
) {
    val total: Int get() = maxOf(read, told ?: 0)

    /** Songs counted by the source that it doesn't show, known once every page was read. */
    val hidden: Int get() = if (cutShort) 0 else total - read
}

data class LinkTrack(val title: String, val artist: String?, val artworkUrl: String?)

enum class LinkTask { OPENING, READING, SAVING }

/** What is being done with a link now, or what stopped it. */
data class LinkWork(
    val task: LinkTask? = null,
    /** What went wrong, and [during] what. */
    val problem: LinkProblem? = null,
    val during: LinkTask? = null,
    /** While [LinkTask.SAVING]: songs put in so far. */
    val saved: Int = 0,
    /** The import that was just saved. */
    val finished: String? = null,
)

enum class LinkProblem {
    /** No web address in the words. */
    NOT_A_LINK,

    /** A link to somewhere no source of Melofy's is. */
    OTHER_SITE,

    /** The source's own link, but to a song, a channel or the like. */
    NOT_A_PLAYLIST,

    /** An endless mix the source makes up for each listener. */
    MIX,

    /** A list that only its owner can open, signed in (Liked music, Watch later). */
    PERSONAL,

    /** No source that reads links is turned on. */
    NO_SOURCE,

    /** Private, deleted, or never there: the source doesn't say which. */
    NOT_THERE,
    OFFLINE,
    SOURCE_ERROR,
    NOT_SAVED,
}
