package com.opentune.app.ui.feature.nowplaying

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.PI
import kotlin.math.sin

/**
 * A song's track as one thin, calm curve with a small dot on it at [shown] (0 to 1, read while
 * drawing). The part played runs from the cover's light to the text colour; the part to come is
 * thinner and faint. The curve is only a shape, always the same: it says nothing about the sound.
 * It runs left to right in every language, as a song's time does. Without [seekable] there is no dot.
 */
@Composable
internal fun WavyTrackLine(shown: () -> Float, dragging: Boolean, seekable: Boolean, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val effects = OpenTuneTheme.effects
    val dot by animateDpAsState(if (dragging && !effects.lessMotion) DotActive else DotIdle, label = "dot")
    val glows = colors.isDark && !effects.solidPanels
    Box(
        modifier.fillMaxWidth().height(LineHeight).drawWithCache {
            val middle = size.height / 2f
            val rise = WaveRise.toPx()
            fun y(fraction: Float) = middle - trackWave(fraction) * rise
            // The curve is worked out once for a size; only where it is split moves with the song.
            val curve = Path().apply {
                val steps = (size.width / WaveStep.toPx()).toInt().coerceAtLeast(1)
                moveTo(0f, y(0f))
                for (step in 1..steps) (step / steps.toFloat()).let { lineTo(size.width * it, y(it)) }
            }
            val played = Stroke(PlayedStroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val toCome = Stroke(ToComeStroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val room = size.height
            onDrawBehind {
                val fraction = shown().coerceIn(0f, 1f)
                val at = Offset(size.width * fraction, y(fraction))
                clipRect(left = at.x, top = 0f, right = size.width + room, bottom = size.height) {
                    drawPath(curve, colors.text.copy(alpha = TO_COME_ALPHA), style = toCome)
                }
                if (fraction > 0f) {
                    clipRect(left = -room, top = 0f, right = at.x, bottom = size.height) {
                        drawPath(curve, Brush.horizontalGradient(listOf(colors.light, colors.text), endX = at.x), style = played)
                    }
                }
                if (seekable) {
                    if (glows) {
                        val reach = GlowReach.toPx()
                        val glow = Brush.radialGradient(listOf(colors.light.copy(alpha = DOT_GLOW), Color.Transparent), center = at, radius = reach)
                        drawCircle(glow, reach, at)
                    }
                    drawCircle(colors.text, dot.toPx(), at)
                }
            }
        },
    )
}

/** A plain straight track, thicker while dragged: the seek bar under the lyrics. */
@Composable
internal fun StraightTrackLine(shown: () -> Float, dragging: Boolean, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val thick by animateDpAsState(if (dragging && !OpenTuneTheme.effects.lessMotion) RodActive else RodIdle, label = "rod")
    Box(
        modifier.fillMaxWidth().height(RodActive).drawBehind {
            val height = thick.toPx()
            val top = (size.height - height) / 2f
            val radius = CornerRadius(height / 2f)
            drawRoundRect(colors.text.copy(alpha = TRACK_ALPHA), Offset(0f, top), Size(size.width, height), radius)
            drawRoundRect(colors.text.copy(alpha = FILL_ALPHA), Offset(0f, top), Size(size.width * shown(), height), radius)
        },
    )
}

/**
 * The height of the track's curve at [fraction] of its length, from -1 (lowest) to 1 (highest): two
 * slow waves of different lengths, so no two crests are alike, settling to a level line at both ends.
 */
internal fun trackWave(fraction: Float): Float {
    val along = fraction.coerceIn(0f, 1f)
    val slow = sin(2 * PI * (SLOW_WAVES * along + SLOW_START)).toFloat()
    val quick = sin(2 * PI * (QUICK_WAVES * along + QUICK_START)).toFloat()
    val swell = settle(along / SETTLES_WITHIN) * settle((1f - along) / SETTLES_WITHIN)
    return swell * (slow + quick * QUICK_SHARE) / (1f + QUICK_SHARE)
}

/** From 0 to 1 with no corner at either end. */
private fun settle(value: Float): Float = value.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

@Preview
@Composable
private fun WavyTrackLinePreview() = OpenTuneTheme { WavyTrackLine({ 0.6f }, dragging = false, seekable = true) }

private const val SLOW_WAVES = 1.5f
private const val SLOW_START = 0.42f
private const val QUICK_WAVES = 2.6f
private const val QUICK_START = 0.1f
private const val QUICK_SHARE = 0.35f
private const val SETTLES_WITHIN = 0.2f

/** The line's room; its curve and dot stay inside, and clear of the times below. */
internal val LineHeight = 32.dp
internal val WaveRise = 8.dp
private val WaveStep = 2.dp
private val PlayedStroke = 2.5.dp
private val ToComeStroke = 1.5.dp
private val DotIdle = 5.dp
private val DotActive = 8.dp
private val GlowReach = 16.dp
private const val DOT_GLOW = 0.45f
private const val TO_COME_ALPHA = 0.34f

private val RodIdle = 4.dp
private val RodActive = 8.dp
private const val TRACK_ALPHA = 0.22f
private const val FILL_ALPHA = 0.88f
