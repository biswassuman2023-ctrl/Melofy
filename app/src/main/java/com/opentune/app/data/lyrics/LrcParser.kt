package com.opentune.app.data.lyrics

import com.opentune.app.domain.model.LyricLine
import com.opentune.app.domain.model.LyricWord
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Reads LRC: `[mm:ss.xx]words`, several stamps before one line, `<mm:ss.xx>` stamps before words,
 * the voice marks `v1:` and `v2:`, `[bg: ...]` lines, and the file's own `[offset:ms]`. A stamp
 * with no words after it ends the line before it. Anything else in brackets is ignored.
 */
internal object LrcParser {

    fun parse(text: String): List<LyricLine> {
        val rows = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val offset = rows.firstNotNullOfOrNull { OFFSET.matchEntire(it)?.groupValues?.get(1)?.toLongOrNull() } ?: 0
        val read = mutableListOf<Stamped>()
        rows.forEach { row ->
            val behind = BACKGROUND.matchEntire(row)
            if (behind != null) {
                backgroundLine(behind.groupValues[1], read.lastOrNull(), offset)?.let { read += it }
            } else {
                read += stampedLines(row, offset)
            }
        }
        // Lines with several stamps come out of order. A background line keeps its place behind its own line.
        return endBySilence(read.sortedBy { it.sortBy })
    }

    private fun stampedLines(row: String, offset: Long): List<Stamped> {
        var rest = row
        val starts = mutableListOf<Duration>()
        while (true) {
            val stamp = LINE_STAMP.matchAt(rest, 0) ?: break
            starts += stamp.time(offset) ?: return emptyList()
            rest = rest.substring(stamp.range.last + 1).trimStart()
        }
        if (starts.isEmpty()) return emptyList()
        val voice = VOICE.matchAt(rest, 0)
        if (voice != null) rest = rest.substring(voice.range.last + 1)
        val (words, end) = words(rest, offset)
        val text = if (words.isEmpty()) rest.replace(WORD_STAMP, "").trim() else words.joinToString("") { it.text }
        return starts.map { start ->
            // Word times are for the first of several stamps only, so the others are timed by line.
            val own = if (start == starts.first()) words else emptyList()
            Stamped(start, LyricLine(text, start, end.takeIf { own.isNotEmpty() }, own, isOtherVoice = voice?.groupValues?.get(1) == "2"))
        }
    }

    private fun backgroundLine(content: String, above: Stamped?, offset: Long): Stamped? {
        val (words, end) = words(content, offset)
        val start = words.firstOrNull()?.start ?: return null
        val line = LyricLine(words.joinToString("") { it.text }, start, end, words, isBackground = true, isOtherVoice = above?.line?.isOtherVoice == true)
        return Stamped(above?.sortBy ?: start, line)
    }

    /** The timed words of a line, and when its last one ends if a closing stamp says so. */
    private fun words(content: String, offset: Long): Pair<List<LyricWord>, Duration?> {
        val stamps = WORD_STAMP.findAll(content).toList()
        if (stamps.isEmpty()) return emptyList<LyricWord>() to null
        val words = mutableListOf<LyricWord>()
        var end: Duration? = null
        stamps.forEachIndexed { index, stamp ->
            val start = stamp.time(offset) ?: return emptyList<LyricWord>() to null
            val until = stamps.getOrNull(index + 1)?.range?.first ?: content.length
            val text = content.substring(stamp.range.last + 1, until)
            words.lastOrNull()?.takeIf { it.end == null }?.let { words[words.lastIndex] = it.copy(end = maxOf(start, it.start)) }
            if (text.isBlank()) end = start else words += LyricWord(text, start)
        }
        if (words.isEmpty()) return emptyList<LyricWord>() to null
        words[0] = words[0].let { it.copy(text = it.text.trimStart()) }
        words[words.lastIndex] = words.last().let { it.copy(text = it.text.trimEnd()) }
        return words to end
    }

    private fun endBySilence(stamped: List<Stamped>): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        stamped.forEach { (_, line) ->
            if (line.text.isNotBlank()) {
                lines += line
            } else {
                val last = lines.lastOrNull()
                if (last != null && last.end == null) lines[lines.lastIndex] = last.copy(end = line.start)
            }
        }
        return lines
    }

    private data class Stamped(val sortBy: Duration, val line: LyricLine)

    /** `mm:ss`, with no fraction or one to three digits of it. Null when it can't be a time. */
    private fun MatchResult.time(offset: Long): Duration? {
        val (minutes, seconds, fraction) = destructured
        val millis = fraction.padEnd(3, '0').toLong()
        val at = (minutes.toLong() * 60 + seconds.toLong()) * 1_000 + millis
        // A positive offset means the words should come sooner.
        return if (seconds.toInt() < 60) (at - offset).coerceAtLeast(0).milliseconds else null
    }

    private const val TIME = "(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?"
    private val LINE_STAMP = Regex("\\[$TIME]")
    private val WORD_STAMP = Regex("<$TIME>")
    private val VOICE = Regex("v([12]):\\s*", RegexOption.IGNORE_CASE)
    private val BACKGROUND = Regex("\\[bg:\\s*(.*)]", RegexOption.IGNORE_CASE)
    private val OFFSET = Regex("\\[offset:\\s*([+-]?\\d{1,6})\\s*]", RegexOption.IGNORE_CASE)
}
