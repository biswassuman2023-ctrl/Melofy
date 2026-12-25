package com.opentune.app.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import com.opentune.app.ui.light.Oklch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The colours of the wordmark's ribbon. The first is Melofy's own pink, exactly; the others are the
 * same colours turned round the wheel, as light and as strong, so each looks made of the same stuff.
 */
internal class RibbonDye(turn: Float, drift: Float) {
    val main = Pink.turned(turn)
    val soft = PinkSoft.turned(turn + drift)
    val pale = PinkPale.turned(turn + drift)
    val dim = PinkDim.turned(turn)
    val dark = PinkDark.turned(turn)
    val deep = PinkDeep.turned(turn)
    val footShade = FootShade.turned(turn)
    val footDeep = FootDeep.turned(turn)

    companion object {
        /** Pink, apricot, sea green and periwinkle; the light side leans a little towards the next. */
        val All = listOf(RibbonDye(0f, 0f), RibbonDye(62f, 22f), RibbonDye(188f, -26f), RibbonDye(286f, -24f))

        fun after(dye: Int): Int = (dye + 1) % All.size
    }
}

private fun Color.turned(degrees: Float): Color =
    if (degrees == 0f) this else Oklch.from(this).run { copy(hue = (hue + degrees + 360f) % 360f) }.toColor()

/** One [dye]'s brushes for the parts of the ribbon, over letters of the colour [ink]. */
internal class RibbonBrushes(dye: RibbonDye, ink: Color) {
    val drop = dye.main

    /** The l's foot goes into the shadow of the ribbon lying over it. */
    val foot = Brush.horizontalGradient(
        0f to ink, 0.21f to lerp(ink, dye.footShade, 0.10f), 0.38f to lerp(ink, dye.footShade, 0.45f),
        0.51f to lerp(ink, dye.footShade, 0.62f), 0.66f to dye.footShade, 1f to dye.footDeep,
        startX = 368.3f, endX = 421.3f,
    )
    val ring = Brush.horizontalGradient(0f to dye.pale, 0.35f to dye.soft, 1f to dye.main, startX = 383.3f, endX = 442.3f)
    val shade = Brush.verticalGradient(0f to dye.main, 0.31f to dye.dim, 0.64f to dye.dark, 1f to dye.deep, startY = 69f, endY = 114f)
    val rising = Brush.horizontalGradient(
        0f to dye.main, 0.37f to lerp(dye.main, ink, 0.42f), 0.69f to lerp(dye.main, ink, 0.72f), 1f to ink,
        startX = 449.3f, endX = 513.3f,
    )
}

/**
 * The middle line of the ribbon, in one go: down the l and along its foot, under the o and once round
 * it, over the foot again and up through the f. It is what a drop of colour follows.
 */
internal class RibbonLine {
    private val measure = PathMeasure().apply { setPath(PathParser().parsePathString(L_LINE + O_LINE + F_LINE).toPath(), false) }
    private val scratch = Path()

    /** Where the o and the f begin along the line, and where it ends. */
    val ring = lengthOf(L_LINE)
    val rising = lengthOf(L_LINE + O_LINE)
    val end = measure.length

    /** The stretch between two places; the same path is used again for the next one asked for. */
    fun stretch(from: Float, to: Float): Path? {
        val start = from.coerceIn(0f, end)
        val stop = to.coerceIn(0f, end)
        if (stop - start < 0.5f) return null
        scratch.reset()
        measure.getSegment(start, stop, scratch, true)
        return scratch
    }

    fun at(distance: Float): Offset = measure.getPosition(distance.coerceIn(0f, end))

    private fun lengthOf(line: String) = PathMeasure().run { setPath(PathParser().parsePathString(line).toPath(), false); length }
}

/** When things happen as a drop runs through the ribbon. Times are in milliseconds since the tap. */
internal object RibbonTiming {
    const val RUN = 1_050
    const val WHOLE = 1_600

    /** How much of the ribbon behind the drop is still coloured where the letters are plain. */
    const val TAIL = 150f

    private val course = CubicBezierEasing(0.32f, 0.12f, 0.36f, 1f)

    /** How far the drop has come. It runs on past the [end], so that its tail leaves too. */
    fun head(time: Float, end: Float): Float = course.transform((time / RUN).coerceIn(0f, 1f)) * (end + TAIL)

    /** When the drop comes past [distance]. */
    fun passes(distance: Float, end: Float): Float {
        var early = 0f
        var late = RUN.toFloat()
        repeat(16) {
            val middle = (early + late) / 2
            if (head(middle, end) < distance) early = middle else late = middle
        }
        return late
    }

    /** How high a letter stands [since] it was nudged, 1 being the most: up at once, a little under, still. */
    fun lift(since: Float): Float {
        if (since <= 0f) return 0f
        val seconds = since / 1_000f
        return (exp(-DAMPING * seconds) * sin(2 * PI * seconds / SWING)).toFloat() * TO_ONE
    }

    private const val SWING = 0.46f
    private const val DAMPING = 7.5f

    /** Brings the highest point of the damped swing to 1. */
    private const val TO_ONE = 2.05f
}

private val Pink = Color(0xFFFF87C3)
private val PinkSoft = Color(0xFFFF9ECE)
private val PinkPale = Color(0xFFFFA4D2)
private val PinkDim = Color(0xFFD7609F)
private val PinkDark = Color(0xFFB03C79)
private val PinkDeep = Color(0xFF893962)
private val FootShade = Color(0xFFA46087)
private val FootDeep = Color(0xFF7A2A55)

/** One goes on where the other ends, without a new beginning: a path is only measured to the next one. */
private const val L_LINE = "M357.2 0L357.2 91.8C357.2 111.8 373.3 128 393.3 128L442.6 128"
private const val O_LINE =
    "C467.2 128 487.2 111.3 487.2 90.6C487.2 69.9 467.2 53.2 442.6 53.2" +
        "C418 53.2 398 69.9 398 90.6C398 111.3 418 128 442.6 128"
private const val F_LINE = "L493.3 128C512.9 128 528.8 111.8 528.8 91.8L528.8 47C528.8 28.7 543.2 14.5 561.1 14.5L569.6 14.5"
