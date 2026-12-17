package com.opentune.app.domain.model

/**
 * A playlist from another service's file. Its songs are looked for in the user's music sources one
 * by one, and go into [playlist], which is made with the first one found.
 */
data class PlaylistImport(val id: String, val name: String, val songs: List<ImportedSong>, val playlist: PlaylistId?) {
    val waiting: Int get() = songs.count { it.state == ImportState.WAITING }
    val added: Int get() = songs.count { it.state == ImportState.ADDED }
    val notFound: List<ImportedSong> get() = songs.filter { it.state == ImportState.NOT_FOUND }
}

/** A song as the file names it. */
data class ImportedSong(val title: String, val artist: String, val album: String? = null, val state: ImportState = ImportState.WAITING)

enum class ImportState { WAITING, ADDED, NOT_FOUND }

/** Why a search for a playlist's songs stopped before its end. What is left waits. */
enum class ImportStop {
    /** No music source could be reached. */
    NO_ANSWER,

    /** No music source is switched on for searching. */
    NO_SOURCE,

    /** Melofy couldn't save what was found. */
    NOT_SAVED,
}

/** The search going on now, or how the last one stopped. */
data class ImportWork(val importing: String? = null, val stopped: ImportStop? = null)

/** What came of reading or writing a file the user chose. */
enum class FileOutcome {
    DONE,

    /** The file couldn't be opened, read or written. */
    UNREADABLE,

    /** It isn't the kind of file that was asked for, or it is damaged. */
    NOT_THIS_KIND,

    /** It was written by a newer Melofy. */
    NEWER,
}
