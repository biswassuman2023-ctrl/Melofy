package com.opentune.app.domain.model

import java.time.Instant
import kotlin.time.Duration

/**
 * A song's details as the library keeps them, whoever they come from: a search result, the queue or
 * the player. [artist] is one display line. Its provider refs are not here: they belong to the
 * song's identity (`song_identity`).
 */
data class SongDetails(
    val id: SongId,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val artworkUrl: String? = null,
    val duration: Duration? = null,
    val isrc: String? = null,
) {
    init {
        require(title.isNotBlank()) { "Song title must not be blank" }
    }
}

/** The artists as one line, as they are shown; null when none is named. */
val Song.artistLine: String?
    get() = artists.joinToString { it.name }.ifBlank { null }

fun Song.details() = SongDetails(id, title, artistLine, album?.title, artwork?.url, duration, isrc)

/** [playCount] is how often it has been played, as far as the play history remembers. */
data class FavouriteSong(val song: Song, val addedAt: Instant, val playCount: Int = 0)

/** A favourite that was taken out: everything needed to put it back as it was. */
data class RemovedFavourite(val details: SongDetails, val addedAt: Instant)

enum class FavouritesSort { RECENTLY_ADDED, TITLE, ARTIST, MOST_PLAYED }

/** A song in the play history: one entry per song, however often it was played. */
data class PlayedSong(val song: Song, val lastPlayedAt: Instant, val playCount: Int)

/** A song taken out of the play history, with everything needed to put it back. */
data class RemovedPlay(val details: SongDetails, val lastPlayedAt: Instant, val playCount: Int)

@JvmInline
value class PlaylistId(val value: String) {
    init {
        require(value.isNotBlank()) { "PlaylistId must not be blank" }
    }

    override fun toString(): String = value
}

/**
 * A playlist the user made. (`Playlist` is a provider's.) [covers] are its first few songs, for its
 * picture.
 */
data class UserPlaylist(
    val id: PlaylistId,
    val name: String,
    val songCount: Int,
    val covers: List<CoverOf>,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        const val MAX_NAME_LENGTH = 100
        const val COVERS = 5

        /** The name as it would be saved, or null when it can't be one: nothing but spaces, or too long. */
        fun validName(name: String): String? =
            name.trim().takeIf { it.isNotEmpty() && it.codePointCount(0, it.length) <= MAX_NAME_LENGTH }
    }
}

/** A song's picture in a mosaic; [name] stands in for a missing one. */
data class CoverOf(val url: String?, val name: String)

fun Song.cover() = CoverOf(artwork?.url, artistLine ?: title)

/** A playlist with its songs, in the user's order. */
data class PlaylistContents(val playlist: UserPlaylist, val songs: List<Song>)

/** A song taken out of a playlist: where it was, and when it had been added. */
data class RemovedPlaylistSong(
    val playlist: PlaylistId,
    val details: SongDetails,
    val position: Int,
    val addedAt: Instant,
)
