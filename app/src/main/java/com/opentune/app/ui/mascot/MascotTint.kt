package com.opentune.app.ui.mascot

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import com.opentune.app.domain.model.SettingsColour
import com.opentune.app.ui.light.CoverColours
import com.opentune.app.ui.light.Oklch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * Another light for the mascot: every colour of its picture turned from its own blue to [hue], as
 * light and as deep as it was, so its shading and glow stay. [spread] says how far its cyan and its
 * violet stay apart from its blue, and on which side; [strength] how colourful it is (0 is silver).
 */
data class MascotTint(val hue: Float, val spread: Float, val strength: Float = 1f) {

    /** Yellow, cyan and pink only look like themselves when they are light, so there it grows brighter. */
    private val lift = maxOf(0.19f * near(YELLOW, 90f), 0.17f * near(CYAN, 45f), 0.12f * near(PINK, 30f))

    /** 1 at the hue [at], and 0 from [reach] away from it. */
    private fun near(at: Float, reach: Float): Float {
        val away = abs(((hue - at) % 360f + 540f) % 360f - 180f)
        return if (away >= reach) 0f else cos(away / reach * Math.PI.toFloat() / 2)
    }

    fun turned(color: Color, brighter: Boolean = false): Color {
        val from = Oklch.from(color)
        val l = from.lightness
        val away = (((from.hue - BLUE) % 360f + 540f) % 360f - 180f).coerceIn(-FURTHEST, FURTHEST)
        return Oklch(
            lightness = if (brighter) (l + 4f * l * (1f - l) * lift).coerceIn(0f, 1f) else l,
            chroma = from.chroma * strength,
            hue = (hue + away * spread + 360f) % 360f,
        ).toColor().copy(alpha = color.alpha)
    }

    /** The colours the page round it takes, as a cover would give them. */
    val cover: CoverColours
        get() = CoverColours(
            hue = (hue + 12f * spread + 360f) % 360f,
            chroma = 0.12f * strength,
            secondHue = (hue - 44f * spread + 360f) % 360f,
            secondChroma = 0.12f * strength,
        )

    /**
     * [picture] in this light. Turning a colour is slow, so it is done for a grid of colours and each
     * pixel takes its place between its eight neighbours there. Not for the main thread.
     */
    fun turned(picture: Bitmap): Bitmap {
        val grid = grid()
        val pixels = IntArray(picture.width * picture.height)
        picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
        for (i in pixels.indices) if (pixels[i] ushr 24 != 0) pixels[i] = between(grid, pixels[i])
        return Bitmap.createBitmap(pixels, picture.width, picture.height, Bitmap.Config.ARGB_8888)
    }

    private fun grid() = FloatArray(SIDE * SIDE * SIDE * 3).also { grid ->
        for (r in 0 until SIDE) for (g in 0 until SIDE) for (b in 0 until SIDE) {
            val color = turned(Color(r / LAST, g / LAST, b / LAST), brighter = true)
            val at = ((r * SIDE + g) * SIDE + b) * 3
            grid[at] = color.red * 255f
            grid[at + 1] = color.green * 255f
            grid[at + 2] = color.blue * 255f
        }
    }

    private fun between(grid: FloatArray, pixel: Int): Int {
        val r = (pixel shr 16 and 0xFF) * LAST / 255f
        val g = (pixel shr 8 and 0xFF) * LAST / 255f
        val b = (pixel and 0xFF) * LAST / 255f
        val r0 = r.toInt().coerceAtMost(SIDE - 2)
        val g0 = g.toInt().coerceAtMost(SIDE - 2)
        val b0 = b.toInt().coerceAtMost(SIDE - 2)
        var red = 0f
        var green = 0f
        var blue = 0f
        for (corner in 0 until 8) {
            val up = corner shr 2
            val right = corner shr 1 and 1
            val deep = corner and 1
            val share = (if (up == 1) r - r0 else 1 - r + r0) * (if (right == 1) g - g0 else 1 - g + g0) * (if (deep == 1) b - b0 else 1 - b + b0)
            val at = (((r0 + up) * SIDE + g0 + right) * SIDE + b0 + deep) * 3
            red += share * grid[at]
            green += share * grid[at + 1]
            blue += share * grid[at + 2]
        }
        return (pixel and 0xFF000000.toInt()) or (red.roundToInt() shl 16) or (green.roundToInt() shl 8) or blue.roundToInt()
    }

    companion object {
        /** The hue of the mascot's own blue. Its cyan lies about 50 below it, its violet 33 above. */
        private const val BLUE = 262f
        private const val YELLOW = 95f
        private const val CYAN = 205f
        private const val PINK = 354f
        private const val FURTHEST = 70f
        private const val SIDE = 17
        private const val LAST = 16f

        /** The light chosen in Settings; null is the mascot's own blue. [cover] is the playing song's. */
        fun of(choice: SettingsColour, cover: CoverColours?): MascotTint? = when (choice) {
            SettingsColour.BLUE -> null
            SettingsColour.CYAN -> MascotTint(205f, 0.5f)
            SettingsColour.GREEN -> MascotTint(150f, 0.5f)
            SettingsColour.YELLOW -> MascotTint(92f, -0.55f)
            SettingsColour.ORANGE -> MascotTint(52f, -0.6f)
            SettingsColour.RED -> MascotTint(24f, -0.5f)
            SettingsColour.PINK -> MascotTint(354f, -0.6f)
            SettingsColour.PURPLE -> MascotTint(306f, 0.65f)
            SettingsColour.COVER -> cover?.let(::ofCover)
        }

        /** The cover's main colour; its second one, if it has one, comes where the mascot is cyan. */
        private fun ofCover(cover: CoverColours): MascotTint {
            val gap = ((cover.rimHue - cover.hue) % 360f + 540f) % 360f - 180f
            val spread = if (abs(gap) < 1f) 0.45f else (gap / -50f).coerceIn(-1.2f, 1.2f)
            return MascotTint(cover.hue, spread, (cover.strength / 0.11f).coerceAtMost(1f))
        }
    }
}
