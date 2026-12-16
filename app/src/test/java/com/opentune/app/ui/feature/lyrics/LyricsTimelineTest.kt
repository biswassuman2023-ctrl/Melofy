package com.opentune.app.ui.feature.lyrics

import com.opentune.app.domain.model.LyricLine
import com.opentune.app.domain.model.LyricWord
import com.opentune.app.domain.model.Lyrics
import com.opentune.app.domain.model.LyricsTiming
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.PlaybackMoment
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTimelineTest {

    @Test
    fun `a line is lit from its start until the next one starts`() {
        val timeline = timeline(line("one", 1.0), line("two", 3.0))
        assertNull(timeline.reachedAt(0.9.seconds))
        assertEquals(emptySet<Int>(), timeline.litAt(0.9.seconds))
        assertEquals(setOf(0), timeline.litAt(1.seconds))
        assertEquals(setOf(0), timeline.litAt(2.9.seconds))
        assertEquals(setOf(1), timeline.litAt(3.seconds))
        assertEquals("with no end known, the last line stays", setOf(1), timeline.litAt(90.seconds))
    }

    @Test
    fun `overlapping lines are lit together`() {
        val timeline = timeline(line("one", 1.0, 5.0), line("two", 3.0, 4.0), line("three", 6.0))
        assertEquals(setOf(0, 1), timeline.litAt(3.5.seconds))
        assertEquals("a short silence leaves the last line lit", setOf(0, 1), timeline.litAt(4.5.seconds))
        assertEquals(setOf(1), timeline.litAt(5.5.seconds))
        assertEquals(setOf(2), timeline.litAt(6.seconds))
    }

    @Test
    fun `background vocals are lit with their line but never followed`() {
        val timeline = timeline(line("one", 1.0, 3.0), line("(oh)", 2.0, 3.5, background = true), line("two", 4.0))
        assertEquals(0, timeline.reachedAt(2.5.seconds))
        assertEquals(setOf(0), timeline.litAt(1.5.seconds))
        assertEquals(setOf(0, 1), timeline.litAt(2.5.seconds))
    }

    @Test
    fun `a long silence is a row of its own`() {
        val timeline = timeline(line("one", 6.0, 8.0), line("two", 11.0, 12.0), line("three", 20.0, 21.0))
        assertEquals(
            listOf("pause 0..6", "one", "two", "pause 12..20", "three"),
            timeline.rows.map { row ->
                when (row) {
                    is LyricRow.Line -> row.line.text
                    is LyricRow.Pause -> "pause ${row.start.inWholeSeconds}..${row.end.inWholeSeconds}"
                }
            },
        )
        assertEquals(setOf(0), timeline.litAt(2.seconds))
        assertEquals(setOf(3), timeline.litAt(15.seconds))
        assertNull(timeline.lineAt(15.seconds))
        assertEquals("three", timeline.lineAt(20.5.seconds)?.text)
        assertEquals("after the last line nothing is sung", emptySet<Int>(), timeline.litAt(30.seconds))
    }

    @Test
    fun `without a known end no pause is claimed`() {
        assertEquals(2, timeline(line("one", 1.0), line("two", 60.0)).rows.size)
    }

    @Test
    fun `plain lyrics follow nothing`() {
        val timeline = LyricsTimeline(Lyrics(SOURCE, "Test", LyricsTiming.PLAIN, listOf(LyricLine("one"), LyricLine("two"))))
        assertNull(timeline.reachedAt(10.seconds))
        assertTrue(timeline.litAt(10.seconds).isEmpty())
        assertEquals(2, timeline.rows.size)
    }

    @Test
    fun `a word fills from its start to its end`() {
        val line = LyricLine("one two", 1.seconds, 4.seconds, listOf(LyricWord("one ", 1.seconds, 2.seconds), LyricWord("two", 3.seconds)))
        assertNull(line.wordAt(0.5.seconds))
        assertEquals(WordPlace(0, 0.5f), line.wordAt(1.5.seconds))
        assertEquals("between words the last is whole", WordPlace(0, 1f), line.wordAt(2.5.seconds))
        assertEquals("the line's end ends the last word", WordPlace(1, 0.5f), line.wordAt(3.5.seconds))
        assertEquals(WordPlace(1, 1f), line.wordAt(9.seconds))
    }

    @Test
    fun `a small step back is held until playback has caught up`() {
        val playhead = LyricPlayhead()
        assertEquals(5_000.milliseconds, playhead.at(at(5_000)))
        assertEquals(5_000.milliseconds, playhead.at(at(4_980)))
        assertEquals(5_010.milliseconds, playhead.at(at(5_010)))
    }

    @Test
    fun `a jump or another song is followed at once`() {
        val playhead = LyricPlayhead()
        playhead.at(at(5_000))
        assertEquals("an announced jump", 4_900.milliseconds, playhead.at(at(4_900, jumps = 1)))
        assertEquals("far back without one", 1_000.milliseconds, playhead.at(at(1_000, jumps = 1)))
        assertEquals("another song", 900.milliseconds, playhead.at(at(900, jumps = 1, song = "other")))
    }

    private fun at(millis: Int, jumps: Int = 0, song: String = "bus") = PlaybackMoment(SongId(song), millis.milliseconds, true, jumps)

    private fun line(text: String, start: Double, end: Double? = null, background: Boolean = false) =
        LyricLine(text, start.seconds, end?.seconds, isBackground = background)

    private fun timeline(vararg lines: LyricLine) = LyricsTimeline(Lyrics(SOURCE, "Test", LyricsTiming.LINES, lines.toList()))

    private companion object {
        val SOURCE = ProviderId("test")
    }
}
