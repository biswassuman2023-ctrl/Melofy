package com.opentune.app.domain.model

import kotlin.time.Duration

/** How precisely a song's words are timed, least first. */
enum class LyricsTiming { PLAIN, LINES, WORDS }

/** The words of one song, as one source has them. */
data class Lyrics(
    val source: ProviderId,
    val sourceName: String,
    val timing: LyricsTiming,
    /** In the order they are read; never empty. */
    val lines: List<LyricLine>,
    val credit: LyricsCredit = LyricsCredit(),
) {
    init {
        require(lines.isNotEmpty()) { "Lyrics need at least one line" }
    }
}

/**
 * One line. [start] is null only in lyrics without times. [end] is null when the source doesn't
 * say it: a line may be followed by silence, or overlap the next one, so it is never guessed here.
 */
data class LyricLine(
    val text: String,
    val start: Duration? = null,
    val end: Duration? = null,
    /** Their texts, spaces included, make up [text]. Empty when only the line is timed. */
    val words: List<LyricWord> = emptyList(),
    /** Sung behind the line above it. */
    val isBackground: Boolean = false,
    /** Sung by the other voice of a duet, so it stands on the other side. */
    val isOtherVoice: Boolean = false,
)

data class LyricWord(val text: String, val start: Duration, val end: Duration? = null)

/** Where the words come from, and who added them there. The links are web pages. */
data class LyricsCredit(
    val sourceUrl: String? = null,
    val contributor: String? = null,
    val contributorUrl: String? = null,
)

/** What is known of a song whose lyrics are looked for. */
data class LyricsRequest(
    val songId: SongId,
    val title: String,
    /** One display line, such as "Low Signal, Ada Lind". */
    val artist: String?,
    val album: String? = null,
    val duration: Duration? = null,
)

/** What looking for a song's lyrics came to. */
sealed interface LyricsResult {
    data class Found(val lyrics: Lyrics) : LyricsResult

    /** A source says nobody sings on it. */
    data object Instrumental : LyricsResult

    /** Every source was asked and none has it. */
    data object NotFound : LyricsResult

    /** A source couldn't be asked, so nobody knows whether it has the words. */
    data object Unreachable : LyricsResult
}

/** A lyrics source as Settings shows it. */
data class LyricsSource(val id: ProviderId, val name: String, val use: SourceUse)
