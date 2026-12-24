package com.opentune.app.domain.model

/** One of the libraries a server keeps apart ("Music", "Audiobooks"). [id] is the server's own. */
data class ServerFolder(val id: String, val name: String)

/** In which order a server lists its albums. */
enum class AlbumOrder { NAME, ARTIST, NEWEST }

/** An album on the user's own server. What the server doesn't say is null. [id] names the server too. */
data class ServerAlbum(
    val id: String,
    val title: String?,
    val artist: String?,
    val year: Int?,
    val songCount: Int?,
    val artwork: Artwork?,
)

data class ServerArtist(val id: String, val name: String?, val albumCount: Int?, val artwork: Artwork?)

data class ServerArtistPage(val artist: ServerArtist, val albums: List<ServerAlbum>)

data class ServerAlbumPage(val album: ServerAlbum, val songs: List<Song>)

/** Part of a long list. [more]: the server probably has more after it. */
data class ServerPart<T>(val items: List<T>, val more: Boolean)
