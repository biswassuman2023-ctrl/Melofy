package com.opentune.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.tooling.preview.Preview
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlinx.coroutines.launch

/**
 * Melofy's wordmark, drawn to the approved reference: no font has these letters, whose l runs into
 * the pink ribbon of the o and out of it into the f. Outlines only, so it is sharp at any size. The
 * letters are white in the dark theme and the text colour in the light one, where white would be
 * lost; the ribbon is the same in both. [onNight]: it lies on a scene that is dark in both themes.
 * The caller gives the width.
 *
 * **Pressed,** a drop of the next colour runs through the ribbon: down the l, under the o and round
 * it, dyeing it, and out through the f, whose letters turn plain again behind it. The letters beside
 * it lift as it passes. Presses don't wait for each other: each sends its own drop after the last.
 * With less motion the colour only fades. It leads nowhere, so TalkBack passes over it.
 */
@Composable
fun MelofyWordmark(modifier: Modifier = Modifier, onNight: Boolean = false) {
    val colors = OpenTuneTheme.colors
    val lessMotion by rememberUpdatedState(OpenTuneTheme.effects.lessMotion)
    val ink = if (colors.isDark || onNight) Color.White else colors.text
    val scope = rememberCoroutineScope()
    var settled by rememberSaveable { mutableIntStateOf(0) }
    val drops = remember { mutableStateListOf<Drop>() }
    val press = remember { Animatable(0f) }
    fun send() {
        if (drops.size == MOST_DROPS) return
        val drop = Drop(RibbonDye.after(drops.lastOrNull()?.dye ?: settled), fades = lessMotion)
        drops += drop
        scope.launch {
            drop.time.animateTo(drop.lasts.toFloat(), tween(drop.lasts, easing = LinearEasing))
            settled = drop.dye
            drops -= drop
        }
    }
    Box(
        modifier
            .heightIn(min = ControlSize.Touch)
            .clearAndSetSemantics { testTag = WORDMARK_TAG }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        scope.launch { press.animateTo(1f, tween(Motion.PRESS)) }
                        tryAwaitRelease()
                        scope.launch { press.animateTo(0f, tween(Motion.PRESS * 2)) }
                    },
                    onTap = { send() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .aspectRatio(WIDTH / HEIGHT)
                .graphicsLayer {
                    val size = if (lessMotion) 1f else 1f - (1f - Motion.PRESS_SCALE) * press.value
                    scaleX = size
                    scaleY = size
                }
                .drawWithCache {
                    val mark = Mark(ink)
                    onDrawBehind {
                        scale(size.width / WIDTH, size.height / HEIGHT, pivot = Offset.Zero) { with(mark) { draw(settled, drops) } }
                    }
                },
        )
    }
}

/** A colour on its way through the ribbon. One that [fades] stays where it is and only appears. */
private class Drop(val dye: Int, val fades: Boolean) {
    val lasts = if (fades) Motion.LESS_MOTION_FADE else RibbonTiming.WHOLE
    val time = Animatable(0f)
}

/** The outlines and brushes, made once for a size and theme; only drawing happens in each frame. */
private class Mark(private val ink: Color) {
    private val m = outline(M)
    private val e = outline(E)
    private val y = outline(Y)
    private val l = outline(L)
    private val ring = outline(RING)
    private val shade = outline(RING_SHADE)
    private val f = outline(F)
    private val line = RibbonLine()
    private val dyes = RibbonDye.All.map { RibbonBrushes(it, ink) }
    private val nudgeE = RibbonTiming.passes(FOOT, line.end)
    private val nudgeY = RibbonTiming.passes(line.rising + FOOT, line.end)

    fun DrawScope.draw(settled: Int, drops: List<Drop>) {
        letter(m, drops, nudgeE + NEXT_LETTER)
        letter(e, drops, nudgeE)
        letter(y, drops, nudgeY)
        val still = dyes[settled]
        part(l, still.foot, drops, from = 0f) { foot }
        drops.forEach { trail(l, it, 0f, line.ring, Across) }
        part(ring, still.ring, drops, from = line.ring + UNDER) { ring }
        part(shade, still.shade, drops, from = line.ring + UNDER) { shade }
        drops.forEach { glint(ring, it, line.ring, line.rising) }
        part(f, still.rising, drops, from = line.rising) { rising }
        drops.forEach {
            trail(f, it, line.rising, line.end, AcrossBar)
            glint(f, it, line.rising, line.end)
        }
    }

    private fun DrawScope.letter(outline: Path, drops: List<Drop>, nudge: Float) {
        var lift = 0f
        drops.forEach { if (!it.fades) lift += RibbonTiming.lift(it.time.value - nudge) }
        translate(top = -LIFT * lift) { drawPath(outline, ink) }
    }

    /** A part in its [still] colours, and over them those of each drop as far as it has come, beginning at [from]. */
    private inline fun DrawScope.part(outline: Path, still: Brush, drops: List<Drop>, from: Float, brush: RibbonBrushes.() -> Brush) {
        drawPath(outline, still)
        drops.forEach { drop ->
            val dyed = dyes[drop.dye].brush()
            val head = RibbonTiming.head(drop.time.value, line.end)
            when {
                drop.fades -> drawPath(outline, dyed, alpha = drop.time.value / drop.lasts)
                head >= line.end -> drawPath(outline, dyed)
                else -> line.stretch(from, head)?.let {
                    clipPath(outline) {
                        drawPath(it, dyed, style = Across)
                        drawCircle(dyed, front(head - from), line.at(head))
                    }
                }
            }
        }
    }

    /**
     * The colour in a plain letter, which has the line between [from] and [to]: full at the drop, and
     * gone a little way behind it. Without its ends it would be seen where the ribbon crosses itself.
     */
    private fun DrawScope.trail(outline: Path, drop: Drop, from: Float, to: Float, across: Stroke) {
        val head = RibbonTiming.head(drop.time.value, line.end)
        if (drop.fades || head <= from || head >= to + RibbonTiming.TAIL) return
        val color = dyes[drop.dye].drop.copy(alpha = TRAIL_LAYER)
        clipPath(outline) {
            for (layer in 1..TRAIL_LAYERS) {
                val back = head - RibbonTiming.TAIL * layer / TRAIL_LAYERS
                line.stretch(maxOf(from, back), minOf(to, head))?.let { drawPath(it, color, style = across) }
            }
            if (head < to) drawCircle(dyes[drop.dye].drop, front(head - from), line.at(head))
        }
    }

    /** The drop's round front, as wide as the ribbon once it is far enough from where a part begins. */
    private fun front(gone: Float) = gone.coerceIn(0f, HALF_RIBBON)

    /** The light on the drop itself, while it is between two places of the line. */
    private fun DrawScope.glint(outline: Path, drop: Drop, from: Float, to: Float) {
        val head = RibbonTiming.head(drop.time.value, line.end)
        if (drop.fades || head <= from || head >= to) return
        val strength = minOf(1f, (head - from) / GLINT_REACH, (to - head) / GLINT_REACH)
        val at = line.at(head)
        val light = Brush.radialGradient(0f to Color.White.copy(alpha = GLINT * strength), 1f to Color.White.copy(alpha = 0f), center = at, radius = GLINT_REACH)
        clipPath(outline) { drawCircle(light, GLINT_REACH, at) }
    }
}

private fun outline(data: String): Path = PathParser().parsePathString(data).toPath().apply { fillType = PathFillType.EvenOdd }

internal const val WORDMARK_TAG = "wordmark"

/** More would only be a blur. */
private const val MOST_DROPS = 4

/** How far down the l the drop is when the e feels it, and how much later the m does. */
private const val FOOT = 95f
private const val NEXT_LETTER = 70f
private const val LIFT = 17f
private const val TRAIL_LAYERS = 32
private const val TRAIL_LAYER = 0.12f
private const val GLINT = 0.8f
private const val GLINT_REACH = 34f

private const val HALF_RIBBON = 14.4f

/** Wider than the ribbon, whose outline cuts it. */
private val Across = Stroke(width = 42f)

/** Reaches the end of the f's bar as well. */
private val AcrossBar = Stroke(width = 84f)

/** The o's line begins under the f, so that nothing of its beginning is seen. */
private const val UNDER = 1.5f

/** The space the outlines below are drawn in. */
private const val WIDTH = 702.8f
private const val HEIGHT = 181.1f

private const val M =
    "M0 39L24.1 39L26.3 57.8C32.3 44.5 49.3 36.7 68.3 36.7C88.3 36.7 102.9 44 109.7 57.8" +
        "C116.8 44 132.8 36.7 151.8 36.7C180.3 36.7 195.7 53 195.7 82L195.7 141.9L165.9 141.9L165.9 86" +
        "C165.9 69 157.8 60.8 142.8 60.8C124.3 60.8 112.7 72 112.7 90L112.7 141.9L83.1 141.9L83.1 86" +
        "C83.1 69 74.9 60.8 59.9 60.8C41.5 60.8 29.9 72 29.9 90L29.9 141.9L0 141.9Z"
private const val E =
    "M333.1 106.2L302.8 106.2C299.3 117.4 287.8 122.6 270.3 122.6C249.3 122.6 236.7 113.5 235.9 97.2L333.3 97.2" +
        "L333.3 89C333.3 56 309.3 36.7 269.8 36.7C228.8 36.7 204.5 56.5 204.5 90.2C204.5 124.5 228.8 144.1 270.3 144.1" +
        "C307.8 144.1 329.3 131 333.1 106.2ZM235.7 79C237.8 65.5 249.3 58.1 269.3 58.1C289.3 58.1 300.3 65.5 301.9 79Z"
private const val L =
    "M342.7 0L371.6 0L371.6 91.8C371.6 104.2 380.9 113.8 393.3 113.8L442.8 113.8L442.8 142.2L393.3 142.2" +
        "C364.9 142.2 342.7 120 342.7 91.8Z"
private const val RING =
    "M442.6 39C475.08 39 501.4 62.1 501.4 90.6C501.4 119.1 475.08 142.2 442.6 142.2" +
        "C410.12 142.2 383.8 119.1 383.8 90.6C383.8 62.1 410.12 39 442.6 39ZM442.8 67.4" +
        "C459.59 67.4 473.2 77.79 473.2 90.6C473.2 103.41 459.59 113.8 442.8 113.8C426.01 113.8 412.4 103.41 412.4 90.6" +
        "C412.4 77.79 426.01 67.4 442.8 67.4Z"
private const val RING_SHADE =
    "M442.6 39C475.1 39 501.4 62.1 501.4 90.6C501.4 99 499.2 107 495.2 113.8L442.8 113.8" +
        "C459.6 113.8 473.2 103.4 473.2 90.6C473.2 77.8 459.6 67.4 442.8 67.4Z"
private const val F =
    "M442.8 113.8L493.3 113.8C505.1 113.8 514.3 104.2 514.3 91.8L514.3 47C514.3 20.2 534.9 0 561.3 0L569.6 0" +
        "L569.6 29L560.9 29C551.7 29 545.7 32.4 543.7 38.7L569.7 38.7L569.7 61.9L543.2 61.9L543.2 91.8" +
        "C543.2 120 521.3 142.2 493.3 142.2L442.8 142.2Z"
private const val Y =
    "M573.5 39L606.3 39L640.3 117.4L671.3 39L702.8 39L663.8 124C645.3 165 632.3 181 602.8 181" +
        "C594.8 181 587.3 179.8 581.6 177.6L581.6 158.9L597.3 158.9C610.8 158.9 616.8 155.5 623.9 142.1Z"

@Preview
@Composable
private fun WordmarkPreview() {
    OpenTuneTheme { MelofyWordmark() }
}
