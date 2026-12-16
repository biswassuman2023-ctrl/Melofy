package com.opentune.app.data.lyrics

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.opentune.app.domain.model.LyricLine
import com.opentune.app.domain.model.LyricWord
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Reads LRCLIB's Lyricsfile 1.0 (YAML), which can time every word and say where a line ends. Its
 * `offset_ms` is left alone, because the draft doesn't settle which way it counts. References and
 * repeated keys are refused (the YAML reader's own defaults).
 */
internal object LyricsfileParser {

    /** Throws when the file isn't a Lyricsfile 1.0. */
    fun parse(text: String): List<LyricLine> {
        val file = yaml.decodeFromString(File.serializer(), text)
        require(file.version == VERSION) { "Unknown Lyricsfile version" }
        val timed = file.lines.filter { it.text.isNotBlank() && it.startMs >= 0 }.sortedBy { it.startMs }.map { it.toLine() }
        return timed.ifEmpty { PlainLyrics.parse(file.plain.orEmpty()) }
    }

    private fun Line.toLine(): LyricLine {
        val words = words.filter { it.text.isNotEmpty() && it.startMs >= 0 }
        val start = startMs.milliseconds
        val end = endMs?.takeIf { it > startMs }?.milliseconds
        if (words.isEmpty()) return LyricLine(text.trim(), start, end)
        val timed = words.mapIndexed { index, word ->
            val next = words.getOrNull(index + 1)?.startMs
            LyricWord(word.text, word.startMs.milliseconds, (word.endMs ?: next)?.takeIf { it >= word.startMs }?.milliseconds)
        }
        return LyricLine(timed.joinToString("") { it.text }, start, end ?: timed.last().end, timed)
    }

    private val yaml = Yaml(configuration = YamlConfiguration(strictMode = false))
    private const val VERSION = "1.0"

    @Serializable
    private class File(val version: String, val lines: List<Line> = emptyList(), val plain: String? = null)

    @Serializable
    private class Line(
        val text: String,
        @SerialName("start_ms") val startMs: Long,
        @SerialName("end_ms") val endMs: Long? = null,
        val words: List<Word> = emptyList(),
    )

    @Serializable
    private class Word(
        val text: String,
        @SerialName("start_ms") val startMs: Long,
        @SerialName("end_ms") val endMs: Long? = null,
    )
}

/** Words with no times at all. */
internal object PlainLyrics {
    fun parse(text: String): List<LyricLine> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { LyricLine(it) }
}
