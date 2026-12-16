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
import io.ktor.http.encodeURLPathPart
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable

/**
 * Unison (unison.betterlyrics.org), lyrics its users add for YouTube videos. It is asked only by
 * video id: what it sends has no length, so a search by name could never be confirmed. Free for
 * projects that aren't sold; it asks for its name, and the contributor's, beside the words.
 */
@Singleton
class UnisonProvider @Inject constructor(private val http: LyricsHttp) : LyricsProvider {
    override val id = ProviderId("unison")
    override val displayName = "Unison"
    override val rank = 10

    private val gate = http.gate()
    private val matcher = TrackMatcher()

    override suspend fun find(request: LyricsRequest, refs: Set<ProviderRef>): AppResult<LyricsAnswer> {
        val video = refs.firstOrNull { it.providerId == YOUTUBE }?.externalId ?: return notFound
        return when (val got = http.get<UnisonReply>(gate, "$HOME/lyrics", mapOf("v" to video))) {
            is AppResult.Failure -> got
            is AppResult.Success -> got.value.data?.takeIf { got.value.success && it.isAbout(request, video) }?.answer(video) ?: notFound
        }
    }

    /**
     * Words for this very video are this recording's. Words the service carried over from another
     * video still have to name the same song in the same version; their length is the service's word.
     */
    private fun UnisonRecord.isAbout(request: LyricsRequest, video: String): Boolean {
        if (videoId == video) return true
        val wanted = TrackDescriptor(request.title, listOfNotNull(request.artist), request.album, request.duration)
        val found = TrackDescriptor(song ?: return false, listOfNotNull(artist), album, request.duration)
        return matcher.evaluate(wanted, found) is MatchDecision.Accepted
    }

    private fun UnisonRecord.answer(video: String): AppResult<LyricsAnswer> {
        val words = lyrics?.takeIf { it.isNotBlank() } ?: return notFound
        val format = when (format?.lowercase()) {
            "ttml" -> LyricsFormat.TTML
            "lrc" -> LyricsFormat.LRC
            "plain" -> LyricsFormat.PLAIN
            else -> return notFound
        }
        val credit = LyricsCredit(
            sourceUrl = "$HOME/song/${(videoId ?: video).encodeURLPathPart()}",
            contributor = submitter?.displayName?.trim()?.take(LONGEST_NAME)?.ifEmpty { null },
            contributorUrl = submitter?.keyId?.ifBlank { null }?.let { "$HOME/curator/${it.encodeURLPathPart()}" },
        )
        return AppResult.Success(LyricsAnswer.Words(listOf(LyricsDocument(format, words)), credit))
    }

    private companion object {
        const val HOME = "https://unison.betterlyrics.org"
        const val LONGEST_NAME = 60
        val YOUTUBE = ProviderId("youtube")
        val notFound = AppResult.Failure(AppError.NotFound)
    }
}

@Serializable
internal class UnisonReply(val success: Boolean = false, val data: UnisonRecord? = null)

@Serializable
internal class UnisonRecord(
    val videoId: String? = null,
    val song: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val lyrics: String? = null,
    val format: String? = null,
    val submitter: UnisonSubmitter? = null,
)

@Serializable
internal class UnisonSubmitter(val displayName: String? = null, val keyId: String? = null)
