package com.opentune.app.data.lyrics

import com.opentune.app.domain.model.LyricLine
import com.opentune.app.domain.model.LyricsTiming
import com.opentune.app.provider.api.LyricsFormat
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every lyrics format, well-formed, odd and hostile. All words here are made up. */
class LyricsParserTest {

    @Test
    fun `LRC lines are read with one, two and three digits of a second`() {
        val lines = lrc("[ti:Night]\n[00:01.5]one\n[00:02.25]two\n[00:03.125]three\n[01:04]four")
        assertEquals(listOf("one", "two", "three", "four"), lines.map { it.text })
        assertEquals(listOf(1_500, 2_250, 3_125, 64_000).map { it.milliseconds }, lines.map { it.start })
        assertTrue(lines.all { it.end == null && it.words.isEmpty() })
    }

    @Test
    fun `an LRC line with several stamps is sung each time, in order`() {
        val lines = lrc("[00:10.00][00:30.00]again\n[00:20.00]between")
        assertEquals(listOf("again", "between", "again"), lines.map { it.text })
    }

    @Test
    fun `an empty LRC stamp ends the line before it`() {
        val lines = lrc("[00:01.00]one\n[00:04.00]\n[00:20.00]two")
        assertEquals(listOf("one", "two"), lines.map { it.text })
        assertEquals(4.seconds, lines[0].end)
        assertNull(lines[1].end)
    }

    @Test
    fun `LRC word stamps time each word, and a closing stamp ends the last`() {
        val parsed = parse(LyricsFormat.LRC, "[00:10.00]<00:10.00>The <00:10.50>last <00:11.00>bus<00:11.80>")
        assertEquals(LyricsTiming.WORDS, parsed.timing)
        val line = parsed.lines.single()
        assertEquals("The last bus", line.text)
        assertEquals(listOf("The ", "last ", "bus"), line.words.map { it.text })
        assertEquals(listOf(10.5, 11.0, 11.8).map { it.seconds }, line.words.map { it.end })
        assertEquals(11.8.seconds, line.end)
    }

    @Test
    fun `LRC voices and background vocals are told apart`() {
        val lines = lrc("[00:01.00]v1: one\n[00:03.00]v2: two\n[bg: <00:04.00>(oh <00:04.50>oh)<00:05.00>]\n[00:06.00]three")
        assertEquals(listOf("one", "two", "(oh oh)", "three"), lines.map { it.text })
        assertEquals(listOf(false, true, true, false), lines.map { it.isOtherVoice })
        assertEquals(listOf(false, false, true, false), lines.map { it.isBackground })
    }

    @Test
    fun `an LRC offset moves every time, and never before the start`() {
        val lines = lrc("[offset:+500]\n[00:00.20]one\n[00:02.00]two")
        assertEquals(listOf(Duration.ZERO, 1.5.seconds), lines.map { it.start })
    }

    @Test
    fun `nonsense in LRC is left out`() {
        val lines = lrc("[00:75.00]no such second\nno stamp\n[by:someone]\n[00:01.00]one\r\n[00:02.00] two ")
        assertEquals(listOf("one", "two"), lines.map { it.text })
    }

    @Test
    fun `a Lyricsfile gives words, overlapping lines and their ends`() {
        val parsed = parse(
            LyricsFormat.LYRICSFILE,
            """
            version: '1.0'
            metadata:
              title: Night Bus Home
              something_new: 3
            lines:
              - text: The last bus
                start_ms: 1000
                end_ms: 4000
                words:
                  - { text: 'The ', start_ms: 1000, end_ms: 1400 }
                  - { text: 'last ', start_ms: 1500 }
                  - { text: bus, start_ms: 2000, end_ms: 3900 }
              - text: hold on
                start_ms: 3500
            """.trimIndent(),
        )
        assertEquals(LyricsTiming.WORDS, parsed.timing)
        assertEquals("The last bus", parsed.lines[0].text)
        assertEquals(2.seconds, parsed.lines[0].words[1].end)
        assertEquals(4.seconds, parsed.lines[0].end)
        assertNull(parsed.lines[1].end)
    }

    @Test
    fun `a Lyricsfile without timed lines gives its plain words`() {
        val parsed = parse(LyricsFormat.LYRICSFILE, "version: '1.0'\nplain: |\n  one\n\n  two\n")
        assertEquals(LyricsTiming.PLAIN, parsed.timing)
        assertEquals(listOf("one", "two"), parsed.lines.map { it.text })
    }

    @Test
    fun `other versions, repeated keys and references are refused`() {
        assertNull(LyricsParser.parse(LyricsFormat.LYRICSFILE, "version: '2.0'\nplain: one"))
        assertNull(LyricsParser.parse(LyricsFormat.LYRICSFILE, "version: '1.0'\nplain: one\nplain: two"))
        assertNull(LyricsParser.parse(LyricsFormat.LYRICSFILE, "version: '1.0'\nmetadata: &a one\nplain: *a"))
        assertNull(LyricsParser.parse(LyricsFormat.LYRICSFILE, "version: '1.0'\nlines: " + "[".repeat(200_000)))
    }

    @Test
    fun `TTML gives words, voices and background vocals`() = TtmlSamples.DUET.let { sample ->
        val parsed = parse(LyricsFormat.TTML, sample)
        TtmlSamples.checkDuet(parsed)
    }

    @Test
    fun `TTML with only timed lines is line by line`() {
        val parsed = parse(LyricsFormat.TTML, TtmlSamples.LINES)
        assertEquals(LyricsTiming.LINES, parsed.timing)
        assertEquals(listOf("one & one", "two"), parsed.lines.map { it.text })
        assertEquals(listOf(5.seconds, 65.5.seconds), parsed.lines.map { it.start })
    }

    @Test
    fun `TTML with a document type, or broken, gives nothing`() {
        assertNull(LyricsParser.parse(LyricsFormat.TTML, "<!DOCTYPE tt [<!ENTITY a \"b\">]><tt><body><p begin=\"1\">&a;</p></body></tt>"))
        assertNull(LyricsParser.parse(LyricsFormat.TTML, "<tt><body><p begin=\"1\">one</body></tt>"))
        assertNull(LyricsParser.parse(LyricsFormat.TTML, ""))
    }

    @Test
    fun `TTML times are read in every form`() {
        val expected = mapOf("12.5" to 12_500, "12s" to 12_000, "500ms" to 500, "2m" to 120_000, "1h" to 3_600_000, "1:02.5" to 62_500, "01:00:01.25" to 3_601_250)
        expected.forEach { (text, millis) -> assertEquals(text, millis.milliseconds, TtmlParser.time(text)) }
        listOf(null, "", "soon", "1:2:3:4", "-1", "1:").forEach { assertNull("$it", TtmlParser.time(it)) }
    }

    @Test
    fun `plain words keep their order and lose empty lines`() {
        val parsed = parse(LyricsFormat.PLAIN, "one\r\n\r\n  two  \n")
        assertEquals(LyricsTiming.PLAIN, parsed.timing)
        assertEquals(listOf("one", "two"), parsed.lines.map { it.text })
    }

    @Test
    fun `lyrics that are too long are refused`() {
        assertNull(LyricsParser.parse(LyricsFormat.PLAIN, "a\n".repeat(600_000)))
        assertNull(LyricsParser.parse(LyricsFormat.PLAIN, "a\n".repeat(3_000)))
        assertNull(LyricsParser.parse(LyricsFormat.PLAIN, "a".repeat(5_000)))
    }

    private fun lrc(text: String): List<LyricLine> = parse(LyricsFormat.LRC, text).lines

    private fun parse(format: LyricsFormat, text: String) = checkNotNull(LyricsParser.parse(format, text))
}
