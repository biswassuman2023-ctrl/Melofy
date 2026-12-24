package com.opentune.app.provider.opensubsonic

import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SourceFormat
import com.opentune.app.provider.api.CatalogSong
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What the server sends; what Melofy doesn't use is ignored. */
@Serializable
internal class SubsonicEnvelope(@SerialName("subsonic-response") val answer: SubsonicAnswer? = null)

@Serializable
internal class SubsonicAnswer(
    val status: String? = null,
    val error: SubsonicError? = null,
    val song: SubsonicSong? = null,
    @SerialName("searchResult3") val found: SubsonicFound? = null,
    val musicFolders: SubsonicFolders? = null,
    val albumList2: SubsonicAlbums? = null,
    val artists: SubsonicIndexes? = null,
    val artist: SubsonicFullArtist? = null,
    val album: SubsonicAlbum? = null,
)

@Serializable
internal class SubsonicError(val code: Int = 0)

@Serializable
internal class SubsonicFound(val song: List<SubsonicSong> = emptyList())

@Serializable
internal class SubsonicArtist(val name: String? = null)

@Serializable
internal class SubsonicSong(
    val id: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val artists: List<SubsonicArtist>? = null,
    val album: String? = null,
    val coverArt: String? = null,
    val duration: Long? = null,
    val size: Long? = null,
    val contentType: String? = null,
    val suffix: String? = null,
    /** In kbit/s. */
    val bitRate: Int? = null,
    /** Bits a sample and hertz: only newer servers say these, and 0 means not known. */
    val bitDepth: Int? = null,
    val samplingRate: Int? = null,
    val isVideo: Boolean = false,
    /** One code from older servers, a list from newer ones. */
    val isrc: JsonElement? = null,
)

/** The server's own words about its file, and whether [version] is that file. */
internal fun SubsonicSong.sourceFormat(version: ServedVersion) = SourceFormat(
    codec = suffix?.takeIf { it.isNotBlank() }?.uppercase(),
    bitDepth = bitDepth?.takeIf { it > 0 },
    sampleRate = samplingRate?.takeIf { it > 0 },
    bitrate = bitRate?.takeIf { it in 1..MOST_KBPS }?.let { it * 1_000 },
    isSentAsItIs = version.isOriginal,
)

private const val MOST_KBPS = 1_000_000

/** A song as the rest of Melofy knows it; null when it can't be played or named. */
internal fun SubsonicSong.toCatalogSong(provider: ProviderId, account: ServerAccount): CatalogSong? {
    val songId = id?.takeIf { it.isNotBlank() } ?: return null
    val name = title?.takeIf { it.isNotBlank() } ?: return null
    if (isVideo) return null
    val names = artists.orEmpty().mapNotNull { it.name?.takeIf(String::isNotBlank) }.ifEmpty { listOfNotNull(artist?.takeIf { it.isNotBlank() }) }
    return CatalogSong(
        ref = ProviderRef(provider, "${account.key}/$songId"),
        title = name,
        artists = names.map { ArtistCredit(it) },
        album = album?.takeIf { it.isNotBlank() }?.let { AlbumCredit(it) },
        duration = duration?.takeIf { it > 0 }?.seconds,
        artwork = coverArt?.takeIf { it.isNotBlank() }?.let { Artwork(ServerCover(account.key, it).toUrl()) },
        isrc = isrc.firstText(),
    )
}

internal fun JsonElement?.firstText(): String? = when (this) {
    is JsonPrimitive -> contentOrNull
    is JsonArray -> (firstOrNull() as? JsonPrimitive)?.contentOrNull
    else -> null
}?.takeIf { it.isNotBlank() }
