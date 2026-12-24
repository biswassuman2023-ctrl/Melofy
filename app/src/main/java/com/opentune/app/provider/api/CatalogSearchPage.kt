package com.opentune.app.provider.api

import com.opentune.app.domain.model.Album
import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.Artist
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.Playlist
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import kotlin.time.Duration

/**
 * A song as a provider reports it: normalized metadata keyed by the provider's own [ref],
 * without a Melofy [SongId]. Provider adapters map their DTOs into this type. [isrc] is set only
 * when the provider really reports one (YouTube leaves it null).
 */
data class CatalogSong(
    val ref: ProviderRef,
    val title: String,
    val artists: List<ArtistCredit>,
    val album: AlbumCredit?,
    val duration: Duration?,
    val artwork: Artwork?,
    val isrc: String? = null,
    val explicit: Boolean = false,
) {
    init {
        require(title.isNotBlank()) { "Song title must not be blank" }
    }

    fun toSong(id: SongId): Song = Song(
        id = id,
        title = title,
        artists = artists,
        album = album,
        duration = duration,
        artwork = artwork,
        refs = setOf(ref),
        isrc = isrc,
        explicit = explicit,
    )
}

/** One provider's answer to a search. */
data class CatalogSearchPage(
    val songs: List<CatalogSong> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
)
