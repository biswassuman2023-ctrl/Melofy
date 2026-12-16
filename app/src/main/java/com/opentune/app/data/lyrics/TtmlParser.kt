package com.opentune.app.data.lyrics

import com.opentune.app.domain.model.LyricLine
import com.opentune.app.domain.model.LyricWord
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/**
 * Reads the part of TTML that lyrics use: timed `p` lines, timed `span` words, background vocals
 * (`role="x-bg"`) and the two voices of a duet (`agent`). Translations and transliterations inside
 * a line are skipped. Names are compared without their prefix, because Android's parser and the
 * desktop one report prefixes differently.
 */
internal object TtmlParser {

    /** Throws when it isn't well-formed XML, or brings its own document type or entities. */
    fun parse(text: String): List<LyricLine> {
        require(!text.contains("<!DOCTYPE", ignoreCase = true) && !text.contains("<!ENTITY", ignoreCase = true)) { "Document types are refused" }
        val reader = TtmlReader()
        with(SAXParserFactory.newInstance().newSAXParser().xmlReader) {
            // Android's parser otherwise refuses careless files that use a prefix without declaring it.
            setFeature("http://xml.org/sax/features/namespaces", false)
            contentHandler = reader
            errorHandler = reader
            parse(InputSource(StringReader(text.trimStart('\uFEFF', ' ', '\r', '\n', '\t'))))
        }
        return reader.lines()
    }

    /** `12.3`, `12.3s`, `500ms`, `1m`, `1h`, `1:02.3` or `1:01:02.3`. */
    internal fun time(value: String?): Duration? {
        val text = value?.trim().orEmpty()
        UNIT_TIME.matchEntire(text)?.let { match ->
            val number = match.groupValues[1].toDoubleOrNull() ?: return null
            return (number * MILLIS.getValue(match.groupValues[2])).toLong().milliseconds
        }
        val parts = text.split(":")
        if (parts.size !in 2..3) return null
        var seconds = 0.0
        parts.forEach { part ->
            if (!CLOCK_PART.matches(part)) return null
            seconds = seconds * 60 + part.toDouble()
        }
        return (seconds * 1_000).toLong().milliseconds
    }

    private val UNIT_TIME = Regex("(\\d{1,7}(?:\\.\\d{1,9})?)(h|ms|m|s|)")
    private val CLOCK_PART = Regex("\\d{1,3}(?:\\.\\d{1,9})?")
    private val MILLIS = mapOf("h" to 3_600_000.0, "m" to 60_000.0, "s" to 1_000.0, "" to 1_000.0, "ms" to 1.0)
}

private class TtmlReader : DefaultHandler() {
    private val read = mutableListOf<Read>()
    private val agentTypes = mutableMapOf<String, String>()
    private val agentsInOrder = mutableListOf<String>()

    private val open = ArrayDeque<String>()
    private var main: Draft? = null
    private var behind: Draft? = null
    private var agent: String? = null

    /** The word being read, and how deep inside it a nested tag is. */
    private var word: Triple<Duration, Duration?, StringBuilder>? = null
    private var skippedFrom = -1

    fun lines(): List<LyricLine> {
        val singers = agentsInOrder.filter { agentTypes[it] != "group" }.distinct()
        return read.sortedBy { it.sortBy }.map { it.line.copy(isOtherVoice = it.agent != null && singers.indexOf(it.agent) > 0) }
    }

    override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
        val name = plain(localName, qName)
        open.addLast(name)
        if (skippedFrom >= 0) return
        when (name) {
            "agent" -> attributes["id"]?.let { agentTypes[it] = attributes["type"].orEmpty() }
            "p" -> {
                main = Draft(TtmlParser.time(attributes["begin"]), TtmlParser.time(attributes["end"]))
                behind = null
                agent = attributes["agent"]
                agent?.let { if (it !in agentsInOrder) agentsInOrder += it }
            }
            "span" -> startSpan(attributes)
            "br" -> text(" ")
        }
    }

    private fun startSpan(attributes: Attributes) {
        if (main == null) return
        val role = attributes["role"]
        when {
            role == "x-bg" -> behind = Draft(TtmlParser.time(attributes["begin"]), TtmlParser.time(attributes["end"])).also { it.depth = open.size }
            role != null && role.startsWith("x-") -> skippedFrom = open.size
            word == null -> TtmlParser.time(attributes["begin"])?.let { begin ->
                word = Triple(begin, TtmlParser.time(attributes["end"])?.takeIf { it >= begin }, StringBuilder())
                current?.wordDepth = open.size
            }
        }
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        if (skippedFrom < 0) text(String(ch, start, length))
    }

    private fun text(part: String) {
        val line = current ?: return
        val inWord = word
        if (inWord != null) inWord.third.append(part) else line.loose(part)
    }

    override fun endElement(uri: String?, localName: String?, qName: String?) {
        val depth = open.size
        val name = open.removeLast()
        if (skippedFrom >= 0) {
            if (depth == skippedFrom) skippedFrom = -1
            return
        }
        when (name) {
            "span" -> endSpan(depth)
            "p" -> endLine()
        }
    }

    private fun endSpan(depth: Int) {
        val line = current ?: return
        val done = word
        if (done != null && line.wordDepth == depth) {
            line.add(done.first, done.second, done.third.toString())
            word = null
        } else if (behind?.depth == depth) {
            finishedBehind += behind ?: return
            behind = null
        }
    }

    private fun endLine() {
        val line = main?.build(isBackground = false)
        val start = line?.start ?: finishedBehind.firstNotNullOfOrNull { it.build(true)?.start }
        if (start != null) {
            line?.let { read += Read(start, it, agent) }
            finishedBehind.mapNotNull { it.build(isBackground = true) }.forEach { read += Read(start, it, agent) }
        } else if (line != null) {
            read += Read(Duration.ZERO, line, agent)
        }
        finishedBehind.clear()
        main = null
        behind = null
        word = null
    }

    private val finishedBehind = mutableListOf<Draft>()
    private val current: Draft? get() = behind ?: main

    private class Read(val sortBy: Duration, val line: LyricLine, val agent: String?)

    private fun plain(localName: String?, qName: String?): String = localName.orEmpty().ifEmpty { qName.orEmpty() }.substringAfterLast(':')

    private operator fun Attributes.get(name: String): String? =
        (0 until length).firstOrNull { plain(getLocalName(it), getQName(it)) == name }?.let(::getValue)
}

/** A line being read: its timed words, and whatever text stands between them. */
private class Draft(private val begin: Duration?, private val end: Duration?) {
    var depth = 0
    var wordDepth = 0
    private val words = mutableListOf<LyricWord>()
    private val untimed = StringBuilder()

    fun loose(part: String) {
        val last = words.lastOrNull()
        // Text after a word belongs to it: usually the space before the next one.
        if (last == null) untimed.append(part) else words[words.lastIndex] = last.copy(text = last.text + part)
    }

    fun add(start: Duration, until: Duration?, text: String) {
        if (text.isEmpty()) return
        words += LyricWord(text, start, until)
    }

    fun build(isBackground: Boolean): LyricLine? {
        val spaced = words.mapIndexed { index, word ->
            val one = word.text.replace(SPACES, " ")
            val lead = if (index == 0) (untimed.toString().replace(SPACES, " ") + one).trimStart() else one
            word.copy(text = if (index == words.lastIndex) lead.trimEnd() else lead)
        }.filter { it.text.isNotEmpty() }
        val text = if (spaced.isEmpty()) untimed.toString().replace(SPACES, " ").trim() else spaced.joinToString("") { it.text }
        if (text.isBlank()) return null
        val start = begin ?: spaced.firstOrNull()?.start
        return LyricLine(
            text = text,
            start = start,
            end = (end ?: spaced.lastOrNull()?.end)?.takeIf { start != null && it > start },
            words = if (start == null) emptyList() else spaced,
            isBackground = isBackground,
        )
    }

    private companion object {
        val SPACES = Regex("\\s+")
    }
}
