package com.opentune.app.data.importing

import com.opentune.app.domain.model.FileSongState
import com.opentune.app.domain.model.UserPlaylist
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A playlist as Spotify's file has it. */
internal data class SpotifyPlaylist(val name: String, val entries: List<SpotifyEntry>) {

    /** The same for the same name and the same entries, so a file read twice is recognised. */
    fun fingerprint(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(name.encodeToByteArray())
        entries.forEach { digest.update("\n${it.title}\t${it.artist}\t${it.album}\t${it.state}".encodeToByteArray()) }
        return digest.digest().take(FINGERPRINT_BYTES).joinToString("") { "%02x".format(it) }
    }
}

/** One entry, in the playlist's order. [seconds] is known only for the user's own files. */
internal data class SpotifyEntry(
    val title: String,
    val artist: String?,
    val album: String?,
    val state: FileSongState = FileSongState.WAITING,
    val seconds: Int? = null,
)

/**
 * Reads what Spotify's "Download your data" sends: `Playlist1.json` and the like, the liked songs of
 * `YourLibrary.json` ([likedName] is what those are called here), or the whole ZIP with them in it.
 * Only names are read, and nothing is written anywhere. Null when there is nothing of that kind.
 */
internal fun readSpotifyFile(file: ByteArray, likedName: String): List<SpotifyPlaylist>? {
    if (!file.isZip()) return readSpotifyJson(file.decodeToString(), likedName)
    val found = file.playlistFiles().mapNotNull { readSpotifyJson(it.decodeToString(), likedName) }.toList()
    return found.flatten().takeIf { found.isNotEmpty() }
}

internal fun readSpotifyJson(text: String, likedName: String): List<SpotifyPlaylist>? {
    val root = try {
        Json.parseToJsonElement(text.removePrefix(BYTE_ORDER_MARK)) as? JsonObject
    } catch (_: SerializationException) {
        null
    } ?: return null
    val playlists = root["playlists"] as? JsonArray
    val liked = root["tracks"] as? JsonArray
    if (playlists == null && liked == null) return null
    val found = playlists.orEmpty().mapNotNull { (it as? JsonObject)?.playlist() } +
        listOfNotNull(liked?.let { songs -> SpotifyPlaylist(likedName, songs.entries { it.song("track", "artist", "album") }) })
    return found.filter { it.entries.isNotEmpty() }
}

private fun JsonObject.playlist(): SpotifyPlaylist? {
    val name = text("name")?.let { UserPlaylist.validName(it.take(UserPlaylist.MAX_NAME_LENGTH / 2)) } ?: return null
    val items = this["items"] as? JsonArray ?: return null
    return SpotifyPlaylist(name, items.entries { it.entry() })
}

/** An item holds one of these; the others are null. */
private fun JsonObject.entry(): SpotifyEntry {
    part("track")?.let { return it.song("trackName", "artistName", "albumName") }
    part("episode")?.let { return SpotifyEntry(it.text("episodeName").orEmpty(), it.text("showName"), null, FileSongState.EPISODE) }
    part("audiobook")?.let {
        return SpotifyEntry(it.text("chapterName") ?: it.text("audiobookName").orEmpty(), it.text("audiobookName"), null, FileSongState.EPISODE)
    }
    part("localTrack")?.let { return it.local() }
    return SpotifyEntry("", null, null, FileSongState.UNNAMED)
}

private fun JsonObject.song(title: String, artist: String, album: String): SpotifyEntry {
    val name = text(title) ?: return SpotifyEntry("", text(artist), text(album), FileSongState.UNNAMED)
    return SpotifyEntry(name, text(artist), text(album))
}

/** `spotify:local:artist:album:title:seconds`, each part written as in a web address; any may be empty. */
private fun JsonObject.local(): SpotifyEntry {
    val parts = text("uri")?.removePrefix(LOCAL)?.split(':').orEmpty().map(::decoded)
    val title = parts.getOrNull(2)?.ifBlank { null } ?: text("trackName") ?: text("name")
    return SpotifyEntry(
        title = title.orEmpty(),
        artist = parts.getOrNull(0)?.ifBlank { null } ?: text("artistName"),
        album = parts.getOrNull(1)?.ifBlank { null } ?: text("albumName"),
        state = if (title == null) FileSongState.UNNAMED else FileSongState.LOCAL,
        seconds = parts.getOrNull(3)?.toIntOrNull()?.takeIf { it > 0 },
    )
}

private fun decoded(part: String): String = try {
    URLDecoder.decode(part, "UTF-8").trim().take(LONGEST_NAME)
} catch (_: IllegalArgumentException) {
    part.take(LONGEST_NAME)
}

/** In order; a song that stands there again is said to be a repeat. */
private fun JsonArray.entries(read: (JsonObject) -> SpotifyEntry): List<SpotifyEntry> {
    val seen = HashSet<Any>()
    return take(MOST_SONGS).mapNotNull { entry: JsonElement ->
        val it = read(entry as? JsonObject ?: return@mapNotNull null)
        val again = it.state == FileSongState.WAITING && !seen.add(Triple(it.title, it.artist, it.album))
        if (again) it.copy(state = FileSongState.REPEAT) else it
    }
}

private fun JsonObject.part(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.take(LONGEST_NAME)

private fun ByteArray.isZip(): Boolean = size > ZIP_START.size && ZIP_START.indices.all { this[it] == ZIP_START[it] }

/**
 * The files in the ZIP that can hold playlists, one at a time; everything else in it is passed over
 * unread. A damaged ZIP gives what came before the damage.
 */
private fun ByteArray.playlistFiles(): Sequence<ByteArray> = sequence {
    ZipInputStream(ByteArrayInputStream(this@playlistFiles)).use { zip ->
        var read = 0
        while (read < MOST_FILES) {
            val entry = orNull { zip.nextEntry } ?: break
            if (entry.isDirectory || !PLAYLIST_FILE.matches(entry.name.substringAfterLast('/').substringAfterLast('\\'))) continue
            yield(orNull { zip.readAtMost(LONGEST_FILE) } ?: break)
            read++
        }
    }
}

/** Java's own reader throws either for a ZIP that is damaged. */
private fun <T> orNull(read: () -> T): T? = try {
    read()
} catch (_: IOException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

/** What a small ZIP unpacks to can be endless, so the size it claims is not believed. */
private fun ZipInputStream.readAtMost(most: Int): ByteArray {
    val whole = ByteArrayOutputStream()
    val part = ByteArray(PART)
    while (true) {
        val count = read(part)
        if (count < 0) return whole.toByteArray()
        if (whole.size() + count > most) throw IOException("The file is too long")
        whole.write(part, 0, count)
    }
}

/** Spotify's own limit for one playlist. */
private const val MOST_SONGS = 10_000
private const val LONGEST_NAME = 300
private const val LONGEST_FILE = 16 * 1024 * 1024
private const val MOST_FILES = 50
private const val PART = 64 * 1024
private const val FINGERPRINT_BYTES = 16
private const val LOCAL = "spotify:local:"
private const val BYTE_ORDER_MARK = "\uFEFF"
private val ZIP_START = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
private val PLAYLIST_FILE = Regex("(Playlist\\d*|YourLibrary)\\.json", RegexOption.IGNORE_CASE)
