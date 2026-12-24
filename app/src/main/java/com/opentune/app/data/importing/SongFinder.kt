package com.opentune.app.data.importing

import com.opentune.app.domain.model.CatalogStatus
import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.artistLine
import com.opentune.app.domain.repository.CatalogRepository
import com.opentune.app.provider.resolver.matching.MatchConfig
import com.opentune.app.provider.resolver.matching.MatchDecision
import com.opentune.app.provider.resolver.matching.TextNormalizer
import com.opentune.app.provider.resolver.matching.TitleParser
import com.opentune.app.provider.resolver.matching.TrackDescriptor
import com.opentune.app.provider.resolver.matching.TrackMatcher
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.lastOrNull

/** A song as another service's file names it. */
internal data class WantedSong(val title: String, val artist: String?, val album: String? = null)

internal sealed interface Finding {
    /** One recording, for certain. [others] came up too. */
    data class Found(val song: FoundSong, val others: List<FoundSong> = emptyList()) : Finding

    /** The song is there, but only as another version, or as several that differ. */
    data class Unsure(val choices: List<FoundSong>) : Finding
    data object NotThere : Finding

    /** Nobody answered, so nothing is known. */
    data object NoAnswer : Finding
    data object NoSource : Finding
}

/**
 * Looks for a named song in the user's music sources with [TrackMatcher]'s rules, and takes one only
 * if it is certain. The file says neither how long a song is nor whether it is the explicit one, so
 * when the recordings that fit differ in that, the user is asked. A remaster isn't taken for the
 * original here either, though it may stand in for it when a song can't be played (§8.5, D8).
 */
internal class SongFinder @Inject constructor(private val catalog: CatalogRepository) {

    private val config = MatchConfig(equivalentMarkers = emptySet())
    private val matcher = TrackMatcher(config)

    /**
     * Spotify writes a version into the title ("Hotel California - Live On MTV, 1994"), and a source may
     * answer those words with other songs. So when nothing fits, the bare title is asked for once too.
     */
    suspend fun find(wanted: WantedSong): Finding {
        val finding = find(wanted, wanted.title)
        val bare = wanted.title.substringBefore(" - ").replace(IN_BRACKETS, "").trim()
        return if (finding != Finding.NotThere || bare.isEmpty() || bare == wanted.title) finding else find(wanted, bare)
    }

    private suspend fun find(wanted: WantedSong, title: String): Finding = when (val answer = ask(listOfNotNull(title, wanted.artist).joinToString(" "))) {
        is Answer.Songs -> judge(wanted, answer.songs)
        Answer.NoAnswer -> Finding.NoAnswer
        Answer.NoSource -> Finding.NoSource
    }

    sealed interface Answer {
        data class Songs(val songs: List<Song>) : Answer
        data object NoAnswer : Answer
        data object NoSource : Answer
    }

    suspend fun ask(words: String): Answer {
        val search = catalog.search(words, setOf(SearchType.SONG)).lastOrNull() ?: return Answer.NoAnswer
        return when {
            search.status == CatalogStatus.NO_PROVIDERS -> Answer.NoSource
            search.results.isEmpty() -> Answer.NoAnswer
            else -> Answer.Songs(search.results.flatMap { it.results.songs })
        }
    }

    fun judge(wanted: WantedSong, songs: List<Song>): Finding {
        val sure = songs.filter { isTheSame(wanted, it) }
        val near = songs.filter { it !in sure && isLike(wanted, it) }
        // The album tells the single from a later re-recording, when a source has it.
        val best = sure.filter { it.isOnAlbum(wanted.album) }.ifEmpty { sure }
        val all = (best + sure + near).distinct().map { it.asFound() }.distinctBy { it.ref }.take(MOST_CHOICES)
        return when {
            all.isEmpty() -> Finding.NotThere
            best.isEmpty() || !areOneRecording(best) -> Finding.Unsure(all)
            else -> Finding.Found(all.first(), all.drop(1))
        }
    }

    private fun isTheSame(wanted: WantedSong, song: Song): Boolean {
        val artist = wanted.artist ?: return false
        // The file has no length, so each result is compared with its own.
        val length = song.duration ?: ANY_LENGTH
        return matcher.evaluate(
            TrackDescriptor(wanted.title, listOf(artist), wanted.album, length),
            TrackDescriptor(song.title, song.artists.map { it.name }, song.album?.title, length),
        ) is MatchDecision.Accepted
    }

    /** The same song by its bare title and artist, whatever version it is. */
    private fun isLike(wanted: WantedSong, song: Song): Boolean {
        val artists = wanted.artist?.let { TextNormalizer.artistNames(listOf(it)) }
        if (artists != null && (artists intersect TextNormalizer.artistNames(song.artists.map { it.name })).isEmpty()) return false
        return alike(TitleParser.parse(wanted.title).core, TitleParser.parse(song.title).core)
    }

    private fun Song.isOnAlbum(name: String?): Boolean =
        alike(TitleParser.albumCore(name) ?: return false, TitleParser.albumCore(album?.title) ?: return false)

    private fun alike(a: String, b: String) = a.isNotEmpty() && b.isNotEmpty() && TextNormalizer.similarity(a, b) >= config.minTitleSimilarity

    private fun areOneRecording(songs: List<Song>): Boolean {
        val lengths = songs.mapNotNull { it.duration }
        val sameLength = lengths.isEmpty() || lengths.max() - lengths.min() <= config.toleranceFor(lengths.min())
        return sameLength && songs.distinctBy { it.explicit }.size == 1
    }

    internal companion object {
        const val MOST_CHOICES = 8
        val ANY_LENGTH: Duration = 3.minutes
        val IN_BRACKETS = Regex("\\s*[(\\[].*")
    }
}

internal fun Song.asFound() = FoundSong(refs.first(), title, artistLine, album?.title, artwork?.url, duration, explicit)
