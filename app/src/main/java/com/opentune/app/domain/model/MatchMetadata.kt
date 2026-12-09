package com.opentune.app.domain.model

import kotlin.time.Duration

/**
 * What playback knows about a song beyond its provider refs, so the same recording can later be
 * looked for on another provider (CLAUDE.md §8.5). Plain values as the catalogue gave them; the
 * matcher normalises them itself. It is only a search hint: it never proves anything on its own.
 */
data class MatchMetadata(
    val title: String,
    val artists: List<String>,
    val album: String? = null,
    val duration: Duration? = null,
    val isrc: String? = null,
) {
    init {
        require(title.isNotBlank()) { "Match title must not be blank" }
        require(artists.isNotEmpty() && artists.none { it.isBlank() }) { "Match needs non-blank artist names" }
        require(album == null || album.isNotBlank()) { "Match album must not be blank" }
        require(duration == null || duration.isPositive()) { "Match duration must be positive" }
        require(isrc == null || isrc.isNotBlank()) { "Match ISRC must not be blank" }
    }
}

/**
 * This song's [MatchMetadata], or null when it has no artist name to match on. Blank artist names
 * and album titles, and non-positive durations, are left out rather than failing.
 */
fun Song.matchMetadata(): MatchMetadata? {
    val names = artists.map { it.name }.filter { it.isNotBlank() }
    if (names.isEmpty()) return null
    return MatchMetadata(
        title = title,
        artists = names,
        album = album?.title?.takeIf { it.isNotBlank() },
        duration = duration?.takeIf { it.isPositive() },
        isrc = isrc?.takeIf { it.isNotBlank() },
    )
}
