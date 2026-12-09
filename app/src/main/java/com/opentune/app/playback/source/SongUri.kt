package com.opentune.app.playback.source

import com.opentune.app.domain.model.MatchMetadata
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.provider.resolver.StreamRequest
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

/**
 * The URI the player is given for a song, in place of a stream URL:
 * `opentune://song/<songId>?ref=<providerId>/<externalId>&ref=...[&t=..&a=..&a=..&al=..&d=..&isrc=..]`.
 *
 * It names the song, its provider refs and, optionally, [match] metadata (title `t`, artists `a`
 * in order, album `al`, duration `d` in milliseconds, `isrc`) for finding the same recording on
 * another provider. The real stream is resolved when the player opens it ([SongStreamDataSource]),
 * so queued items never hold an expiring URL. Every value is percent-encoded; ref order is kept.
 *
 * Size is bounded: the match part is at most [MAX_MATCH_LENGTH] characters and the whole URI at
 * most [MAX_URI_LENGTH]. Build with [of] to fit metadata into that limit.
 */
data class SongUri(val songId: SongId, val refs: List<ProviderRef>, val match: MatchMetadata? = null) {
    init {
        require(refs.isNotEmpty()) { "SongUri needs at least one provider ref" }
        require(baseString().length <= MAX_URI_LENGTH - MAX_MATCH_LENGTH) { "SongUri has too many or too long refs" }
        require(match == null || matchString(match).length <= MAX_MATCH_LENGTH) {
            "SongUri match metadata is longer than $MAX_MATCH_LENGTH characters; build it with SongUri.of"
        }
    }

    fun toUriString(): String = baseString() + match?.let(::matchString).orEmpty()

    /** What the player asks the resolver for when it opens this song. */
    fun toStreamRequest(): StreamRequest = StreamRequest(songId, refs, match)

    override fun toString(): String = toUriString()

    private fun baseString(): String = buildString {
        append(PREFIX).append(encode(songId.value))
        refs.forEachIndexed { index, ref ->
            append(if (index == 0) '?' else '&')
            append(REF).append('=').append(ref.providerId.value).append('/').append(encode(ref.externalId))
        }
    }

    companion object {
        const val SCHEME = "opentune"

        /** Longest URI [parse] accepts and [toUriString] can produce. */
        const val MAX_URI_LENGTH = 8_192

        /** Longest encoded match part (`&t=…&a=……`), so match metadata never dominates the URI. */
        const val MAX_MATCH_LENGTH = 1_024

        /** Longest duration kept as match metadata; anything longer is treated as malformed. */
        val MAX_DURATION = 24.hours

        private const val PREFIX = "$SCHEME://song/"
        private const val REF = "ref"
        private const val TITLE = "t"
        private const val ARTIST = "a"
        private const val ALBUM = "al"
        private const val DURATION = "d"
        private const val ISRC = "isrc"
        private val MATCH_KEYS = setOf(TITLE, ARTIST, ALBUM, DURATION, ISRC)

        /**
         * A song URI carrying as much of [match] as fits in [MAX_MATCH_LENGTH]: the title and the
         * first artist are required (otherwise no metadata is kept), then the duration, ISRC and
         * album, then further artists in order while they fit. Values are dropped, never cut.
         */
        fun of(songId: SongId, refs: List<ProviderRef>, match: MatchMetadata?): SongUri =
            SongUri(songId, refs, match?.let(::fit))

        /**
         * Parses [value], or returns null when it is not a well-formed song URI (as before 3E.2:
         * unknown parameters or a malformed ref make the whole URI invalid). Malformed match
         * metadata only drops the metadata; the song and its refs still parse, so playback through
         * the direct refs never depends on it.
         */
        fun parse(value: String): SongUri? = runCatching {
            if (value.length > MAX_URI_LENGTH || !value.startsWith(PREFIX)) return null
            val rest = value.substring(PREFIX.length)
            val path = rest.substringBefore('?')
            val query = rest.substringAfter('?', missingDelimiterValue = "")
            if (path.isEmpty() || '/' in path || query.isEmpty()) return null
            val refs = mutableListOf<ProviderRef>()
            val matchParams = mutableListOf<Pair<String, String>>()
            for (parameter in query.split('&')) {
                val key = parameter.substringBefore('=', missingDelimiterValue = "")
                val raw = parameter.substringAfter('=', missingDelimiterValue = "")
                when (key) {
                    REF -> refs += parseRef(raw) ?: return null
                    in MATCH_KEYS -> matchParams += key to raw
                    else -> return null
                }
            }
            SongUri(SongId(decode(path)), refs, parseMatch(matchParams))
        }.getOrNull()

        private fun parseRef(value: String): ProviderRef? {
            val providerId = value.substringBefore('/', missingDelimiterValue = "")
            val externalId = value.substringAfter('/', missingDelimiterValue = "")
            if (providerId.isEmpty() || externalId.isEmpty()) return null
            return ProviderRef(ProviderId(providerId), decode(externalId))
        }

        /** The match metadata, or null when there is none or anything about it is malformed. */
        private fun parseMatch(params: List<Pair<String, String>>): MatchMetadata? {
            if (params.isEmpty()) return null
            if (params.sumOf { (key, raw) -> key.length + raw.length + 2 } > MAX_MATCH_LENGTH) return null
            return runCatching {
                val single = params.filter { it.first != ARTIST }.groupBy({ it.first }, { decode(it.second) })
                if (single.values.any { it.size > 1 }) return null
                val duration = single[DURATION]?.single()?.let { text ->
                    text.takeIf { digits -> digits.all { it in '0'..'9' } }?.toLong()?.milliseconds ?: return null
                }
                if (duration != null && duration > MAX_DURATION) return null
                MatchMetadata(
                    title = single[TITLE]?.single() ?: return null,
                    artists = params.filter { it.first == ARTIST }.map { decode(it.second) },
                    album = single[ALBUM]?.single(),
                    duration = duration,
                    isrc = single[ISRC]?.single(),
                )
            }.getOrNull()
        }

        private fun matchString(match: MatchMetadata): String = buildString {
            param(TITLE, match.title)
            match.artists.forEach { param(ARTIST, it) }
            match.album?.let { param(ALBUM, it) }
            match.duration?.let { param(DURATION, it.inWholeMilliseconds.toString()) }
            match.isrc?.let { param(ISRC, it) }
        }

        private fun StringBuilder.param(key: String, value: String) {
            append('&').append(key).append('=').append(encode(value))
        }

        private fun fit(match: MatchMetadata): MatchMetadata? {
            val duration = match.duration?.takeIf { it <= MAX_DURATION && it.inWholeMilliseconds > 0 }
            var fitted = runCatching {
                MatchMetadata(match.title, match.artists.take(1), duration = duration)
            }.getOrNull() ?: return null
            if (matchString(fitted.copy(duration = null)).length > MAX_MATCH_LENGTH) return null
            fun tryAdd(candidate: MatchMetadata) {
                if (matchString(candidate).length <= MAX_MATCH_LENGTH) fitted = candidate
            }
            if (matchString(fitted).length > MAX_MATCH_LENGTH) fitted = fitted.copy(duration = null)
            match.isrc?.let { tryAdd(fitted.copy(isrc = it)) }
            match.album?.let { tryAdd(fitted.copy(album = it)) }
            for (artist in match.artists.drop(1)) {
                val before = fitted
                tryAdd(fitted.copy(artists = fitted.artists + artist))
                if (fitted == before) break
            }
            return fitted
        }

        // URLEncoder writes spaces as '+' and encodes a literal '+' as %2B, so this is lossless.
        private fun encode(text: String): String =
            URLEncoder.encode(text, StandardCharsets.UTF_8.name()).replace("+", "%20")

        private fun decode(text: String): String = URLDecoder.decode(text, StandardCharsets.UTF_8.name())
    }
}
