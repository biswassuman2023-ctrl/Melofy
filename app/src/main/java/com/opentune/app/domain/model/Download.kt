package com.opentune.app.domain.model

/** Why a song is kept on the phone. It stays while one of these wants it. */
sealed interface DownloadOwner {
    /** Itself: the user chose this one song. */
    data object Itself : DownloadOwner
    data object Favourites : DownloadOwner
    data class Playlist(val id: PlaylistId) : DownloadOwner
}

enum class DownloadState { WAITING, DONE, FAILED }

enum class DownloadProblem {
    /** The source no longer has the song. */
    NOT_THERE,
    NO_SPACE,

    /** The source refused, or sent something that isn't the song. */
    REFUSED,
}

/** A song that is, or will be, on the phone. */
data class SongDownload(val song: Song, val state: DownloadState, val problem: DownloadProblem? = null, val bytes: Long? = null)

/** The song being fetched now. [share] is 0 to 1, or null while its size isn't known; [bytes] of [size] are here. */
data class DownloadProgress(val songId: SongId, val share: Float?, val bytes: Long = 0, val size: Long? = null)

/** What one song's menu can offer. */
enum class DownloadMark {
    /** None of its sources may give it to keep. */
    IMPOSSIBLE,
    POSSIBLE,
    WAITING,
    DONE,
    FAILED,
}

/** A whole list (the favourites or a playlist): whether it is kept, and how much of it is or can be on the phone. */
data class ListDownload(val kept: Boolean = false, val possible: Int = 0, val done: Int = 0)
