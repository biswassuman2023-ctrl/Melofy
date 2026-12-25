package com.opentune.app.data.discovery

import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Where the songs to discover are kept: in the app's own files, never backed up. */
class DiscoveryFiles(val pool: File)

/** The songs last found, as the catalogue gave them (no Melofy ids: those are looked up again). */
@Serializable
internal data class SavedPool(val format: Int = FORMAT, val fetchedAt: Long, val songs: List<SavedSong>) {
    companion object {
        const val FORMAT = 1
    }
}

@Serializable
internal data class SavedSong(
    val providerId: String,
    val externalId: String,
    val title: String,
    val artists: List<String>,
    val album: String? = null,
    val durationMs: Long? = null,
    val artworkUrl: String? = null,
)

/** Null for a song that can't be found again or, when it [needsCover], has none. */
internal fun Song.toSaved(needsCover: Boolean = true): SavedSong? {
    val ref = refs.firstOrNull() ?: return null
    val cover = artwork?.url
    if (cover == null && needsCover) return null
    return SavedSong(ref.providerId.value, ref.externalId, title, artists.map { it.name }, album?.title, duration?.inWholeMilliseconds, cover)
}

internal val SavedSong.ref: ProviderRef? get() = runCatching { ProviderRef(ProviderId(providerId), externalId) }.getOrNull()

/** The song under [id], or null when the saved one can't make a song (a damaged file). */
internal fun SavedSong.toSong(id: SongId): Song? = runCatching {
    Song(
        id = id,
        title = title,
        artists = artists.filter { it.isNotBlank() }.map { ArtistCredit(it) },
        album = album?.takeIf { it.isNotBlank() }?.let { AlbumCredit(it) },
        duration = durationMs?.takeIf { it > 0 }?.milliseconds,
        artwork = artworkUrl?.let { Artwork(it) },
        refs = setOf(ProviderRef(ProviderId(providerId), externalId)),
    )
}.getOrNull()

private val poolJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** The saved songs, or null when there are none, or the file is damaged or from a newer version. */
internal fun File.readPool(): SavedPool? = try {
    if (!isFile) null else poolJson.decodeFromString(SavedPool.serializer(), readText()).takeIf { it.format == SavedPool.FORMAT }
} catch (_: IOException) {
    null
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

/** Writes beside the file, then renames, so a half-written file is never read. */
internal fun File.writePool(pool: SavedPool) {
    parentFile?.mkdirs()
    val temporary = File(parentFile, "$name.tmp")
    temporary.writeText(poolJson.encodeToString(SavedPool.serializer(), pool))
    if (!temporary.renameTo(this)) {
        delete()
        if (!temporary.renameTo(this)) throw IOException("Couldn't save the songs to discover")
    }
}
