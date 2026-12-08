package com.opentune.app.playback.source

import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * The URI the player is given for a song, in place of a stream URL:
 * `opentune://song/<songId>?ref=<providerId>/<externalId>&ref=...`.
 *
 * It names the song and its provider refs only. The real stream is resolved when the player
 * opens it ([SongStreamDataSource]), so queued items never hold an expiring URL. The song id and
 * external ids are percent-encoded; ref order is kept.
 */
data class SongUri(val songId: SongId, val refs: List<ProviderRef>) {
    init {
        require(refs.isNotEmpty()) { "SongUri needs at least one provider ref" }
    }

    fun toUriString(): String = buildString {
        append(PREFIX).append(encode(songId.value))
        refs.forEachIndexed { index, ref ->
            append(if (index == 0) '?' else '&')
            append(REF_PARAM).append('=').append(ref.providerId.value).append('/').append(encode(ref.externalId))
        }
    }

    override fun toString(): String = toUriString()

    companion object {
        const val SCHEME = "opentune"
        private const val PREFIX = "$SCHEME://song/"
        private const val REF_PARAM = "ref"

        /** Parses [value], or returns null when it is not a well-formed song URI. */
        fun parse(value: String): SongUri? = runCatching {
            if (!value.startsWith(PREFIX)) return null
            val rest = value.substring(PREFIX.length)
            val path = rest.substringBefore('?')
            val query = rest.substringAfter('?', missingDelimiterValue = "")
            if (path.isEmpty() || '/' in path || query.isEmpty()) return null
            val refs = query.split('&').map { parseRef(it) ?: return null }
            SongUri(SongId(decode(path)), refs)
        }.getOrNull()

        private fun parseRef(parameter: String): ProviderRef? {
            val value = parameter.removePrefix("$REF_PARAM=").takeIf { it != parameter } ?: return null
            val providerId = value.substringBefore('/', missingDelimiterValue = "")
            val externalId = value.substringAfter('/', missingDelimiterValue = "")
            if (providerId.isEmpty() || externalId.isEmpty()) return null
            return ProviderRef(ProviderId(providerId), decode(externalId))
        }

        // URLEncoder writes spaces as '+' and encodes a literal '+' as %2B, so this is lossless.
        private fun encode(text: String): String =
            URLEncoder.encode(text, StandardCharsets.UTF_8.name()).replace("+", "%20")

        private fun decode(text: String): String = URLDecoder.decode(text, StandardCharsets.UTF_8.name())
    }
}
