package com.opentune.app.data.lyrics

import com.opentune.app.domain.model.LyricLine
import com.opentune.app.domain.model.LyricsTiming
import com.opentune.app.provider.api.LyricsFormat
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.hours

/** What a lyrics document says: its lines, and how precisely they are timed. */
data class ParsedLyrics(val timing: LyricsTiming, val lines: List<LyricLine>)

/**
 * Turns a source's document into lines. Documents come from strangers, so one that is too long,
 * malformed or empty gives null, never an exception.
 */
object LyricsParser {

    fun parse(format: LyricsFormat, text: String): ParsedLyrics? {
        if (text.length > MAX_LENGTH) return null
        val lines = try {
            when (format) {
                LyricsFormat.LRC -> LrcParser.parse(text)
                LyricsFormat.LYRICSFILE -> LyricsfileParser.parse(text)
                LyricsFormat.TTML -> TtmlParser.parse(text)
                LyricsFormat.PLAIN -> PlainLyrics.parse(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } catch (_: StackOverflowError) {
            return null // nested without end, on purpose or not
        }
        if (lines.isEmpty() || lines.size > MAX_LINES || lines.any { it.text.length > MAX_LINE }) return null
        return settle(lines)
    }

    /** One line without a time makes all of them plain: half-timed lyrics couldn't be followed. */
    private fun settle(lines: List<LyricLine>): ParsedLyrics {
        val timed = lines.all { line -> line.start?.let { it < LONGEST_SONG } == true }
        return when {
            !timed -> ParsedLyrics(LyricsTiming.PLAIN, lines.map { LyricLine(it.text, isBackground = it.isBackground, isOtherVoice = it.isOtherVoice) })
            lines.any { it.words.isNotEmpty() } -> ParsedLyrics(LyricsTiming.WORDS, lines)
            else -> ParsedLyrics(LyricsTiming.LINES, lines)
        }
    }

    /** The longest word-timed songs stay well under this. */
    private const val MAX_LENGTH = 1_000_000
    private const val MAX_LINES = 2_000
    private const val MAX_LINE = 1_000
    private val LONGEST_SONG = 24.hours
}
