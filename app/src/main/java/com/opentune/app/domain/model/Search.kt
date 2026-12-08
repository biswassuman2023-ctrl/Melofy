package com.opentune.app.domain.model

/** Kinds of item a search can return. */
enum class SearchType { SONG, ARTIST, ALBUM, PLAYLIST }

/** Search results from one source, grouped by [SearchType]. */
data class SearchResults(
    val songs: List<Song> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty()

    /** Types that have at least one result, in [SearchType] order. */
    val presentTypes: Set<SearchType>
        get() = buildSet {
            if (songs.isNotEmpty()) add(SearchType.SONG)
            if (artists.isNotEmpty()) add(SearchType.ARTIST)
            if (albums.isNotEmpty()) add(SearchType.ALBUM)
            if (playlists.isNotEmpty()) add(SearchType.PLAYLIST)
        }

    companion object {
        val EMPTY = SearchResults()
    }
}
