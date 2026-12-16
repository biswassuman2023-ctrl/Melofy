package com.opentune.app.provider.lyrics

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.LyricsCredit
import com.opentune.app.domain.model.LyricsRequest
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.provider.api.LyricsAnswer
import com.opentune.app.provider.api.LyricsDocument
import com.opentune.app.provider.api.LyricsFormat
import com.opentune.app.provider.api.LyricsProvider
import com.opentune.app.provider.resolver.matching.MatchDecision
import com.opentune.app.provider.resolver.matching.TrackDescriptor
import com.opentune.app.provider.resolver.matching.TrackMatcher
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlinx.serialization.Serializable

/**
 * LRCLIB (lrclib.net), an open collection of lyrics with no key. It is asked for the exact
 * recording first and searched only if that fails. Every record must pass the same matcher that
 * guards playback, so a live or sped-up version's words are never taken for this one's.
 */
@Singleton
class LrcLibProvider @Inject constructor(private val http: LyricsHttp) : LyricsProvider {
    override val id = ProviderId("lrclib")
    override val displayName = "LRCLIB"
    override val rank = 20

    private val gate = http.gate()
    private val matcher = TrackMatcher()

    override suspend fun find(request: LyricsRequest, refs: Set<ProviderRef>): AppResult<LyricsAnswer> {
        val artist = request.artist?.takeIf { it.isNotBlank() } ?: return notFound
        // Without a length nothing could be confirmed to be this recording.
        val length = request.duration?.takeIf { it in SHORTEST..LONGEST } ?: return notFound
        val wanted = TrackDescriptor(request.title, listOf(artist), request.album, length)
        val names = mapOf("track_name" to request.title.withoutVideoWords(), "artist_name" to artist.substringBefore(", "))

        val exact = request.album?.takeIf { it.isNotBlank() }?.let { album ->
            val more = mapOf("album_name" to album, "duration" to length.inWholeSeconds.toString())
            when (val got = http.get<LrcLibRecord>(gate, "$API/get", names + more)) {
                is AppResult.Success -> got.value.takeIf { it.isAbout(wanted) }
                is AppResult.Failure -> if (got.error == AppError.NotFound) null else return got
            }
        }
        if (exact != null && (exact.instrumental || exact.precision > 0)) return exact.answer()

        return when (val found = http.get<List<LrcLibRecord>>(gate, "$API/search", names)) {
            is AppResult.Failure -> if (exact != null) exact.answer() else found
            is AppResult.Success -> (listOfNotNull(exact) + found.value.filter { it.isAbout(wanted) }).best(length)?.answer() ?: notFound
        }
    }

    /** The best-timed record; of equals, the one nearest in length. */
    private fun List<LrcLibRecord>.best(length: Duration): LrcLibRecord? = filter { it.instrumental || it.precision >= 0 }
        .sortedWith(
            compareByDescending<LrcLibRecord> { it.precision }
                .thenBy { abs((it.duration ?: 0.0) - length.toDouble(DurationUnit.SECONDS)) },
        )
        .firstOrNull()

    private fun LrcLibRecord.isAbout(wanted: TrackDescriptor): Boolean {
        val title = trackName ?: name ?: return false
        val found = TrackDescriptor(title, listOfNotNull(artistName), albumName?.takeIf { it.isNotBlank() }, duration?.takeIf { it > 0 }?.seconds)
        return matcher.evaluate(wanted, found) is MatchDecision.Accepted
    }

    private fun LrcLibRecord.answer(): AppResult<LyricsAnswer> {
        val documents = listOfNotNull(
            lyricsfile?.takeIf { hasWordSync && it.isNotBlank() }?.let { LyricsDocument(LyricsFormat.LYRICSFILE, it) },
            syncedLyrics?.takeIf { it.isNotBlank() }?.let { LyricsDocument(LyricsFormat.LRC, it) },
            plainLyrics?.takeIf { it.isNotBlank() }?.let { LyricsDocument(LyricsFormat.PLAIN, it) },
        )
        return when {
            documents.isNotEmpty() -> AppResult.Success(LyricsAnswer.Words(documents, LyricsCredit(sourceUrl = HOME)))
            instrumental -> AppResult.Success(LyricsAnswer.Instrumental)
            else -> notFound
        }
    }

    private companion object {
        const val HOME = "https://lrclib.net"
        const val API = "$HOME/api"
        val SHORTEST = 1.seconds
        val LONGEST = 3_600.seconds
        val notFound = AppResult.Failure(AppError.NotFound)
    }
}

/** "(Official Video)" and the like are about the video, not the song. The matcher ignores them by itself. */
internal fun String.withoutVideoWords(): String = replace(VIDEO_WORDS, "").trim().ifEmpty { this }

private val VIDEO_WORDS = Regex("""\s*[(\[][^()\[\]]*\b(?:official|lyrics?|audio|video|visuali[sz]er)\b[^()\[\]]*[)\]]""", RegexOption.IGNORE_CASE)

/** A record as LRCLIB sends it; what it adds later is ignored. */
@Serializable
internal class LrcLibRecord(
    val name: String? = null,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val hasWordSync: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
    val lyricsfile: String? = null,
) {
    /** 2 for timed words, 1 for timed lines, 0 for words alone, -1 for none. */
    val precision: Int
        get() = when {
            hasWordSync && !lyricsfile.isNullOrBlank() -> 2
            !syncedLyrics.isNullOrBlank() -> 1
            !plainLyrics.isNullOrBlank() -> 0
            else -> -1
        }
}
