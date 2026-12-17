package com.opentune.app.data.importing

import com.opentune.app.domain.model.ImportedSong
import com.opentune.app.domain.model.UserPlaylist
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A playlist as another service's file has it. */
internal data class FoundPlaylist(val name: String, val songs: List<ImportedSong>)

/**
 * Reads the files of Spotify's "Download your data": `Playlist1.json` and the like, and the liked
 * songs of `YourLibrary.json` ([likedName] is what those are called here). Only names are read;
 * podcasts and local files without a name are passed over. Null when it is another kind of file.
 */
internal fun readSpotifyFile(text: String, likedName: String): List<FoundPlaylist>? {
    val root = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (_: SerializationException) {
        null
    } ?: return null
    val playlists = root["playlists"] as? JsonArray
    val liked = root["tracks"] as? JsonArray
    if (playlists == null && liked == null) return null
    val found = playlists.orEmpty().mapNotNull { (it as? JsonObject)?.playlist() } +
        listOfNotNull(liked?.let { FoundPlaylist(likedName, it.songs("track", "artist", "album") { song -> song }) })
    return found.filter { it.songs.isNotEmpty() }
}

private fun JsonObject.playlist(): FoundPlaylist? {
    val name = text("name")?.let { UserPlaylist.validName(it.take(UserPlaylist.MAX_NAME_LENGTH / 2)) } ?: return null
    val items = this["items"] as? JsonArray ?: return null
    return FoundPlaylist(name, items.songs("trackName", "artistName", "albumName") { it["track"] as? JsonObject })
}

private fun JsonArray.songs(title: String, artist: String, album: String, song: (JsonObject) -> JsonObject?): List<ImportedSong> =
    mapNotNull { entry: JsonElement ->
        val track = (entry as? JsonObject)?.let(song) ?: return@mapNotNull null
        ImportedSong(track.text(title) ?: return@mapNotNull null, track.text(artist) ?: return@mapNotNull null, track.text(album))
    }.distinctBy { it.title to it.artist }.take(MOST_SONGS)

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.take(LONGEST_NAME)

private const val MOST_SONGS = 10_000
private const val LONGEST_NAME = 300
