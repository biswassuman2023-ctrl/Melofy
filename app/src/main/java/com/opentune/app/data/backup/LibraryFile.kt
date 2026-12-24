package com.opentune.app.data.backup

import com.opentune.app.domain.repository.RestoreProblem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The library as Android's backup carries it: favourites, playlists and the songs in them, with
 * what is needed to play those songs again. Never what was played, how often, or searched for.
 */
@Serializable
internal data class LibraryFile(
    val format: Int = FORMAT,
    val songs: List<FileSong> = emptyList(),
    val favourites: List<FileEntry> = emptyList(),
    val playlists: List<FilePlaylist> = emptyList(),
    /** The account the library belongs to, so that after a reinstall it is never given to another. */
    val owner: String? = null,
) {
    val isEmpty: Boolean get() = favourites.isEmpty() && playlists.isEmpty()

    companion object {
        const val FORMAT = 1
    }
}

@Serializable
internal data class FileSong(
    val id: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val artwork: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    val isrc: String? = null,
    val refs: List<FileRef> = emptyList(),
)

/** What a provider calls the song. */
@Serializable
internal data class FileRef(val provider: String, val id: String)

@Serializable
internal data class FileEntry(val song: String, @SerialName("added_at") val addedAt: Long)

@Serializable
internal data class FilePlaylist(
    val id: String,
    val name: String,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    /** In the user's order. */
    val songs: List<FileEntry> = emptyList(),
)

internal sealed interface ReadFile {
    data class Good(val library: LibraryFile) : ReadFile
    data class Bad(val problem: RestoreProblem) : ReadFile
}

private val json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

internal fun LibraryFile.encode(): String = json.encodeToString(LibraryFile.serializer(), this)

internal fun readLibraryFile(text: String): ReadFile = try {
    val root = json.parseToJsonElement(text).jsonObject
    val format = root["format"]?.jsonPrimitive?.intOrNull
    when {
        format == null || format < 1 -> ReadFile.Bad(RestoreProblem.DAMAGED)
        format > LibraryFile.FORMAT -> ReadFile.Bad(RestoreProblem.NEWER)
        else -> ReadFile.Good(json.decodeFromJsonElement(LibraryFile.serializer(), root))
    }
} catch (_: SerializationException) {
    ReadFile.Bad(RestoreProblem.DAMAGED)
} catch (_: IllegalArgumentException) {
    ReadFile.Bad(RestoreProblem.DAMAGED)
}
