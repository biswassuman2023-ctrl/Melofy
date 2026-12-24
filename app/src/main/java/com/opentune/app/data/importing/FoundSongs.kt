package com.opentune.app.data.importing

import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Recordings as an import's rows keep them: names and where to find them, never an address of a stream. */
@Serializable
private data class KeptSong(
    @SerialName("p") val provider: String,
    @SerialName("i") val id: String,
    @SerialName("t") val title: String,
    @SerialName("a") val artist: String? = null,
    @SerialName("l") val album: String? = null,
    @SerialName("c") val cover: String? = null,
    @SerialName("d") val millis: Long? = null,
    @SerialName("e") val explicit: Boolean = false,
)

internal fun List<FoundSong>.toKept(): String? = takeIf { it.isNotEmpty() }?.let { songs ->
    Json.encodeToString(
        songs.map { KeptSong(it.ref.providerId.value, it.ref.externalId, it.title, it.artist, it.album, it.artworkUrl, it.duration?.inWholeMilliseconds, it.explicit) },
    )
}

/** Nothing for what can't be read: the user can still look for the song again. */
internal fun String?.toFound(): List<FoundSong> = try {
    this?.let { Json.decodeFromString<List<KeptSong>>(it) }.orEmpty().map {
        FoundSong(ProviderRef(ProviderId(it.provider), it.id), it.title, it.artist, it.album, it.cover, it.millis?.milliseconds, it.explicit)
    }
} catch (_: SerializationException) {
    emptyList()
} catch (_: IllegalArgumentException) {
    emptyList()
}

/** How a row names the recording, so that the same one can be counted once. */
internal val FoundSong.key: String get() = "${ref.providerId.value}/${ref.externalId}"
