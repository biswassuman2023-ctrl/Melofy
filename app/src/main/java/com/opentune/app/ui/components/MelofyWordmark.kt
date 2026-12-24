package com.opentune.app.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import com.opentune.app.ui.theme.OpenTuneTheme

/**
 * Melofy's wordmark, drawn to the approved reference: no font has these letters, whose l runs into
 * the pink ribbon of the o and out of it into the f. Outlines only, so it is sharp at any size. The
 * letters are white in the dark theme and the text colour in the light one, where white would be
 * lost; the ribbon is the same in both. Decoration for TalkBack. The caller gives the width.
 */
@Composable
fun MelofyWordmark(modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val ink = if (colors.isDark) Color.White else colors.text
    Spacer(
        modifier.aspectRatio(WIDTH / HEIGHT).clearAndSetSemantics { }.drawWithCache {
            val letters = listOf(M, E, Y).map(::outline)
            val l = outline(L)
            val ring = outline(RING)
            val shade = outline(RING_SHADE)
            val f = outline(F)
            // The l's foot goes into the shadow of the ribbon lying over it.
            val foot = Brush.horizontalGradient(
                0f to ink, 0.21f to ink.mix(FootShade, 0.10f), 0.38f to ink.mix(FootShade, 0.45f),
                0.51f to ink.mix(FootShade, 0.62f), 0.66f to FootShade, 1f to FootDeep,
                startX = 368.3f, endX = 421.3f,
            )
            val ribbon = Brush.horizontalGradient(0f to PinkPale, 0.35f to PinkSoft, 1f to Pink, startX = 383.3f, endX = 442.3f)
            val turning = Brush.verticalGradient(0f to Pink, 0.31f to PinkDim, 0.64f to PinkDark, 1f to PinkDeep, startY = 69f, endY = 114f)
            val rising = Brush.horizontalGradient(
                0f to Pink, 0.37f to Pink.mix(ink, 0.42f), 0.69f to Pink.mix(ink, 0.72f), 1f to ink,
                startX = 449.3f, endX = 513.3f,
            )
            onDrawBehind {
                scale(size.width / WIDTH, size.height / HEIGHT, pivot = Offset.Zero) {
                    letters.forEach { drawPath(it, ink) }
                    drawPath(l, foot)
                    drawPath(ring, ribbon)
                    drawPath(shade, turning)
                    drawPath(f, rising)
                }
            }
        },
    )
}

private fun outline(data: String): Path = PathParser().parsePathString(data).toPath().apply { fillType = PathFillType.EvenOdd }

private fun Color.mix(other: Color, part: Float) = lerp(this, other, part)

private val Pink = Color(0xFFFF87C3)
private val PinkSoft = Color(0xFFFF9ECE)
private val PinkPale = Color(0xFFFFA4D2)
private val PinkDim = Color(0xFFD7609F)
private val PinkDark = Color(0xFFB03C79)
private val PinkDeep = Color(0xFF893962)
private val FootShade = Color(0xFFA46087)
private val FootDeep = Color(0xFF7A2A55)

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
