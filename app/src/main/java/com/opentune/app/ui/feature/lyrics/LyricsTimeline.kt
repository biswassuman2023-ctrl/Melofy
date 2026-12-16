package com.opentune.app.ui.feature.lyrics

import com.opentune.app.domain.model.LyricLine
import com.opentune.app.domain.model.Lyrics
import com.opentune.app.domain.model.LyricsTiming
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** A row of the lyrics list. */
sealed interface LyricRow {
    data class Line(val line: LyricLine) : LyricRow

    /** A stretch of at least [LONG_PAUSE] in which nobody sings. */
    data class Pause(val start: Duration, val end: Duration) : LyricRow
}

/**
 * Which rows are sung when. Nothing here keeps time itself: every question is asked with the
 * time playback reports.
 */
class LyricsTimeline(lyrics: Lyrics) {
    val isTimed: Boolean = lyrics.timing != LyricsTiming.PLAIN
    val rows: List<LyricRow> = if (isTimed) withPauses(lyrics.lines) else lyrics.lines.map { LyricRow.Line(it) }

    /** The rows that can be followed (not background vocals), and when each starts; both in order. */
    private val leading = if (isTimed) rows.indices.filter { rows[it].leads } else emptyList()
    private val starts = leading.map { checkNotNull(rows[it].startTime) }

    /** The row the song has reached, or null before the first one and in lyrics without times. */
    fun reachedAt(time: Duration): Int? {
        if (!isTimed) return null
        var low = 0
        var high = starts.size
        while (low < high) {
            val middle = (low + high) / 2
            if (starts[middle] <= time) low = middle + 1 else high = middle
        }
        return leading.getOrNull(low - 1)
    }

    /**
     * Every row lit at [time]: the one reached, its background vocals once they start, and earlier
     * lines still held while the next has begun. After the last line has ended nothing is lit.
     */
    fun litAt(time: Duration): Set<Int> {
        val reached = reachedAt(time) ?: return emptySet()
        val lit = mutableSetOf<Int>()
        for (index in rows.indices) {
            val row = rows[index]
            val start = row.startTime ?: continue
            if (start > time) continue
            val end = row.endTime
            val held = end != null && time < end
            val belongs = index == reached || (!row.leads && leaderOf(index) == reached && end == null)
            if (held || (belongs && (end == null || index != leading.last()))) lit += index
        }
        return lit
    }

    /** The line being sung at [time], for the player's one line of lyrics; null in a pause. */
    fun lineAt(time: Duration): LyricLine? = reachedAt(time)?.let { (rows[it] as? LyricRow.Line)?.line }

    private fun leaderOf(index: Int): Int? = leading.lastOrNull { it < index }

    private companion object {
        fun withPauses(lines: List<LyricLine>): List<LyricRow> = buildList {
            /** When the singing so far is known to end; null when a line doesn't say. */
            var silentFrom: Duration? = Duration.ZERO
            lines.forEach { line ->
                val start = checkNotNull(line.start)
                val quiet = silentFrom
                if (!line.isBackground) {
                    if (quiet != null && start - quiet >= LONG_PAUSE) add(LyricRow.Pause(quiet, start))
                    silentFrom = if (quiet == null) line.end else line.end?.let { maxOf(it, quiet) }
                } else {
                    silentFrom = if (quiet == null || line.end == null) quiet else maxOf(quiet, line.end)
                }
                add(LyricRow.Line(line))
            }
        }
    }
}

private val LyricRow.leads: Boolean get() = this !is LyricRow.Line || !line.isBackground

internal val LyricRow.startTime: Duration?
    get() = when (this) {
        is LyricRow.Line -> line.start
        is LyricRow.Pause -> start
    }

internal val LyricRow.endTime: Duration?
    get() = when (this) {
        is LyricRow.Line -> line.end
        is LyricRow.Pause -> end
    }

/** The word reached, and how much of it has been sung (0 to 1). */
data class WordPlace(val word: Int, val sung: Float)

/** Where in the line's words [time] is, or null before the first word. Between words the last one is fully sung. */
fun LyricLine.wordAt(time: Duration): WordPlace? {
    val index = words.indexOfLast { it.start <= time }
    if (index < 0) return null
    val word = words[index]
    val end = word.end ?: words.getOrNull(index + 1)?.start ?: end ?: (word.start + UNKNOWN_WORD)
    val length = end - word.start
    return WordPlace(index, if (length <= Duration.ZERO) 1f else ((time - word.start) / length).toFloat().coerceIn(0f, 1f))
}

val LONG_PAUSE = 4.seconds
private val UNKNOWN_WORD = 400.milliseconds
