package com.opentune.app.domain.model

/** Reference to an image (album art, artist photo). Only remote URLs are supported for now. */
data class Artwork(val url: String) {
    init {
        require(url.isNotBlank()) { "Artwork url must not be blank" }
    }
}

/**
 * Artists, albums and playlists are identified by their provider refs for now. They get
 * Melofy ids when they are first persisted (e.g. favourites), the same way songs do.
 */
data class Artist(
    val name: String,
    val artwork: Artwork?,
    val refs: Set<ProviderRef>,
) {
    init {
        require(name.isNotBlank()) { "Artist name must not be blank" }
        require(refs.isNotEmpty()) { "Artist must have at least one provider ref" }
    }
}

data class Album(
    val title: String,
    val artists: List<ArtistCredit>,
    val year: Int?,
    val artwork: Artwork?,
    val refs: Set<ProviderRef>,
) {
    init {
        require(title.isNotBlank()) { "Album title must not be blank" }
        require(refs.isNotEmpty()) { "Album must have at least one provider ref" }
    }
}

data class Playlist(
    val title: String,
    val owner: String?,
    val songCount: Int?,
    val artwork: Artwork?,
    val refs: Set<ProviderRef>,
) {
    init {
        require(title.isNotBlank()) { "Playlist title must not be blank" }
        require(refs.isNotEmpty()) { "Playlist must have at least one provider ref" }
        require(songCount == null || songCount >= 0) { "songCount must not be negative" }
    }
}
