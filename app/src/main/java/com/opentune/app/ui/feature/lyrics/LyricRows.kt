package com.opentune.app.ui.feature.lyrics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.LyricLine
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import com.opentune.app.ui.theme.forText
import kotlin.math.min
import kotlin.time.Duration

/** The words not being sung now. */
internal fun OpenTuneColors.lyricWaiting(): Color = text.copy(alpha = if (isDark) WAITING_IN_DARK else WAITING_IN_LIGHT)

/**
 * One line. While it is [lit] it stands at full strength, word by word when its words are timed;
 * its size and weight never change, so nothing moves. Without times ([onJump] null) it simply reads.
 */
@Composable
internal fun LyricLineRow(line: LyricLine, lit: Boolean, time: () -> Duration?, onJump: (() -> Unit)?, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val effects = OpenTuneTheme.effects
    val strength = animateFloatAsState(if (lit) 1f else 0f, Motion.fade(Motion.LYRIC_LIGHT, effects), label = "lyric")
    var layout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
    val style = if (line.isBackground) OpenTuneType.Section else OpenTuneType.Lyric
    val now = stringResource(R.string.lyrics_line_now)
    val jump = if (onJump == null) {
        Modifier
    } else {
        Modifier.clickable(null, LinePress, onClickLabel = stringResource(R.string.lyrics_jump), onClick = onJump)
    }
    Text(
        text = line.text,
        modifier = modifier
            .fillMaxWidth()
            .then(jump)
            .semantics { if (lit) stateDescription = now }
            .heightIn(min = ControlSize.Touch)
            .padding(vertical = LineGap)
            .padding(horizontal = TextInset)
            .then(if (line.isOtherVoice) Modifier.padding(start = VoiceGap) else Modifier.padding(end = VoiceGap / 2))
            .drawWithContent {
                drawContent()
                val shown = strength.value
                val words = layout ?: return@drawWithContent
                if (shown > 0f) drawSung(line, words, time(), colors.text.copy(alpha = colors.text.alpha * shown), effects.lessMotion)
            },
        color = if (onJump == null) colors.text else colors.lyricWaiting(),
        textAlign = if (line.isOtherVoice) TextAlign.End else TextAlign.Start,
        onTextLayout = { layout = it },
        style = remember(line, style) { style.forText(line.text) },
    )
}

/** The part of [line] sung by [time], over the waiting words. */
private fun DrawScope.drawSung(line: LyricLine, layout: TextLayoutResult, time: Duration?, color: Color, wholeWords: Boolean) {
    if (line.words.isEmpty()) return drawText(layout, color)
    val place = time?.let(line::wordAt) ?: return
    val sung = if (wholeWords) 1f else place.sung
    if (place.word == line.words.lastIndex && sung >= 1f) return drawText(layout, color)
    val length = layout.layoutInput.text.length
    val start = line.words.take(place.word).sumOf { it.text.length }.coerceAtMost(length)
    val end = (start + line.words[place.word].text.trimEnd().length).coerceAtMost(length)
    if (start > 0) clipPath(layout.getPathForRange(0, start)) { drawText(layout, color) }
    if (end > start) drawWord(layout, start, end, sung, color)
}

/** [sung] (0 to 1) of one word, in the direction it is read; a word broken over two lines fills one after the other. */
private fun DrawScope.drawWord(layout: TextLayoutResult, start: Int, end: Int, sung: Float, color: Color) {
    val parts = (layout.getLineForOffset(start)..layout.getLineForOffset(end - 1)).map { row ->
        val from = maxOf(start, layout.getLineStart(row))
        from to layout.getPathForRange(from, minOf(end, layout.getLineEnd(row))).getBounds()
    }
    var left = parts.sumOf { (_, box) -> box.width.toDouble() }.toFloat() * sung
    parts.forEach { (from, box) ->
        val width = min(left, box.width)
        if (width <= 0f) return
        val backwards = layout.getBidiRunDirection(from) == ResolvedTextDirection.Rtl
        val x = if (backwards) box.right - width else box.left
        clipRect(x, box.top, x + width, box.bottom) { drawText(layout, color) }
        left -= width
    }
}

/** A stretch without singing: three dots that fill as it passes. */
@Composable
internal fun LyricPauseRow(pause: LyricRow.Pause, time: () -> Duration?, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    Canvas(
        modifier
            .heightIn(min = ControlSize.Touch)
            .padding(horizontal = TextInset, vertical = Space.Large)
            .size(DotSize * 3 + DotGap * 2, DotSize)
            .clearAndSetSemantics { },
    ) {
        val now = time()
        val passed = if (now == null) 0f else ((now - pause.start) / (pause.end - pause.start)).toFloat().coerceIn(0f, 1f)
        val radius = DotSize.toPx() / 2
        val full = now != null && now < pause.end
        repeat(3) { dot ->
            val centre = Offset(directed(radius + dot * (DotSize + DotGap).toPx()), size.height / 2)
            drawCircle(colors.lyricWaiting().copy(alpha = DOT_WAITING), radius, centre)
            if (full) drawCircle(colors.text, radius, centre, alpha = (passed * 3 - dot).coerceIn(0f, 1f))
        }
    }
}

/** [x] from the start edge, whichever side that is. */
private fun DrawScope.directed(x: Float) = if (layoutDirection == LayoutDirection.Rtl) size.width - x else x

/** Above and below each line; the space between two lines can be pressed too. */
private val LineGap = 10.dp
private val TextInset = 12.dp

/** How far a duet's voices are set in from each other's side. */
private val VoiceGap = 48.dp
private val DotSize = 10.dp
private val DotGap = 10.dp
private val LinePress = PressIndication(RoundedCornerShape(18.dp), shrinks = false)
private const val DOT_WAITING = 0.4f

/** The specification says 0.72 and 0.76; over the whitest cover 0.72 was 4.45:1, just short of 4.5. */
private const val WAITING_IN_DARK = 0.74f
private const val WAITING_IN_LIGHT = 0.76f
