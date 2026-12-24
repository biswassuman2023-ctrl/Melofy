package com.opentune.app.domain.model

import kotlin.time.Duration

/**
 * A playlist from Spotify's file, from the moment the file is read until the user forgets it. Its songs
 * stay in the database; this holds only what a page says about them all.
 */
data class FileImport(
    val id: String,
    val name: String,
    val stage: FileStage,
    val songs: FileSongs,
    /** The picture of the first song found, for a page to show. */
    val artworkUrl: String? = null,
    /** The playlist made from it; null before that, and once the user has deleted it. */
    val playlist: PlaylistId? = null,
    /** A playlist already in the library that came from the same songs. */
    val earlier: String? = null,
)

enum class FileStage {
    /** Read from the file; nobody was asked for anything yet. */
    READ,

    /** Its songs are looked for, or were. */
    LOOKING,

    /** The playlist was made. */
    DONE,
}

/** How many songs of a file's playlist are in which [FileSongState]. Of the first four, only ticked ones count. */
data class FileSongs(
    /** Everything the playlist lists, podcasts too. */
    val total: Int = 0,
    val waiting: Int = 0,
    /** Songs found for certain or chosen by the user. */
    val matched: Int = 0,
    /** Of [matched], each recording once: what the playlist gets. */
    val ready: Int = 0,
    val toCheck: Int = 0,
    val notFound: Int = 0,
    /** Not ticked. */
    val leftOut: Int = 0,
    val local: Int = 0,
    val episodes: Int = 0,
    val unnamed: Int = 0,
    /** The same song again, by the file's own words. */
    val repeats: Int = 0,
    val added: Int = 0,
) {
    /** Songs to look for, or that were looked for. */
    val wanted: Int get() = waiting + matched + toCheck + notFound
    val looked: Int get() = wanted - waiting

    /** Entries the library already has under another entry of this playlist. */
    val sameRecording: Int get() = matched - ready
}

enum class FileSongState {
    WAITING,

    /** One recording is certain, or the user chose it. */
    MATCHED,

    /** Only other versions, or several that differ: the user has to say. */
    CHECK,
    NOT_FOUND,

    /** A file of the user's own that Spotify only played. */
    LOCAL,

    /** A podcast episode or part of an audiobook. */
    EPISODE,

    /** The file doesn't say what it is. */
    UNNAMED,
    REPEAT,

    /** In the playlist that was made. */
    ADDED,
    ;

    /** Whether a recording can be chosen for it. */
    val canBeChosen: Boolean get() = this != EPISODE && this != UNNAMED && this != REPEAT && this != ADDED
}

/** One entry of the file, and the recording it stands for here. */
data class FileTrack(
    val position: Int,
    val title: String,
    val artist: String?,
    val album: String?,
    val state: FileSongState,
    /** Whether the user wants it in the playlist. */
    val picked: Boolean = true,
    val match: FoundSong? = null,
    /** Other recordings that came up, the likeliest first. */
    val choices: List<FoundSong> = emptyList(),
)

/** A recording one of the user's music sources can play. */
data class FoundSong(
    val ref: ProviderRef,
    val title: String,
    val artist: String?,
    val album: String? = null,
    val artworkUrl: String? = null,
    val duration: Duration? = null,
    val explicit: Boolean = false,
)

/** Which entries of a playlist to show. */
enum class FileFilter { ALL, CHECK, NOT_FOUND, NOT_ADDED }

enum class FileTask { READING, LOOKING, SAVING }

/** What is being done with a file's playlist now, or what stopped it. */
data class FileWork(
    val task: FileTask? = null,
    /** The import it is about; null while a file is read. */
    val import: String? = null,
    val problem: ImportStop? = null,
)

/** Why a search for a playlist's songs stopped before its end. What is left waits. */
enum class ImportStop {
    /** No music source could be reached. */
    NO_ANSWER,

    /** No music source is switched on for searching. */
    NO_SOURCE,

    /** Melofy couldn't save what was found. */
    NOT_SAVED,
}

/** What the files the user chose held. */
data class FileReading(
    val outcome: FileOutcome,
    /** The imports they became, in the file's order. */
    val imports: List<String> = emptyList(),
    /** Chosen files that held no playlists, while others did. */
    val skipped: Int = 0,
)

/** What a search for one song by hand gave. */
data class SongChoices(val songs: List<FoundSong> = emptyList(), val problem: ImportStop? = null)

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
