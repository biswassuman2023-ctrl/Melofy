package com.opentune.app.ui.glass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import com.opentune.app.ui.theme.OpenTuneColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** One layer of colour over a panel: a straight fade at an angle, where 180 degrees is downwards. */
internal class Wash(val degrees: Float, vararg stops: Pair<Float, Color>) {
    val stops: List<Pair<Float, Color>> = stops.toList()

    fun brush(): Brush = AngledGradient(degrees, stops)
}

/** The colour of a panel, back to front. */
internal fun washes(kind: GlassKind, look: GlassLook, colors: OpenTuneColors): List<Wash> = when {
    look == GlassLook.SOLID -> listOf(flat(colors.solid))
    look == GlassLook.TINTED ->
        listOf(Wash(170f, 0f to colors.solid.copy(alpha = 0.88f), 1f to colors.solid.copy(alpha = 0.95f)))
    kind == GlassKind.LENS ->
        listOf(Wash(170f, 0f to LensDark.copy(alpha = 0.34f), 1f to LensDark.copy(alpha = 0.46f)))
    kind == GlassKind.ROD && colors.isDark ->
        listOf(Wash(170f, 0f to white(0.20f), 0.55f to white(0.05f), 1f to white(0.12f)))
    kind == GlassKind.ROD -> listOf(Wash(170f, 0f to white(0.72f), 1f to white(0.40f)))
    kind == GlassKind.SLAB ->
        listOf(Wash(135f, 0f to white(0.62f), 0.26f to white(0.10f), 0.62f to white(0.08f), 1f to white(0.40f)))
    colors.isDark -> listOf(
        flat(colors.fieldDeep.copy(alpha = 0.46f)),
        Wash(168f, 0f to white(0.17f), 0.46f to white(0.05f), 1f to white(0.10f)),
    )
    else -> listOf(Wash(170f, 0f to white(0.82f), 1f to colors.field.copy(alpha = 0.66f)))
}

/** The bright rim of a panel: lit from the upper left, taking on the cover's colours further round. */
internal fun rim(colors: OpenTuneColors): Wash =
    if (colors.isDark) {
        Wash(
            150f,
            0f to white(0.85f),
            0.22f to colors.rimA.copy(alpha = 0.45f),
            0.5f to white(0.07f),
            1f to colors.rimB.copy(alpha = 0.70f),
        )
    } else {
        Wash(150f, 0f to Color.White, 0.35f to white(0.75f), 0.7f to colors.rimA, 1f to colors.rimB)
    }

/** Colour caught inside a slab's edge: one of the cover's colours at each corner. */
internal fun slabGlow(colors: OpenTuneColors): Wash =
    Wash(135f, 0f to colors.rimA, 0.4f to colors.rimA.copy(alpha = 0f), 0.6f to colors.rimB.copy(alpha = 0f), 1f to colors.rimB)

/** How strong the soft highlight in a frosted panel's upper corner is. */
internal const val FROST_GLOW = 0.17f

/** How much more colourful things are seen through frosted glass. */
internal const val FROST_SATURATION = 1.9f

internal fun white(alpha: Float) = Color.White.copy(alpha = alpha)

private val LensDark = Color(0xFF0A080C)

private fun flat(color: Color) = Wash(180f, 0f to color, 1f to color)

/** A fade across a panel of any size that reaches its corners exactly, as in the design. */
private class AngledGradient(degrees: Float, private val stops: List<Pair<Float, Color>>) : ShaderBrush() {
    private val x = sin(degrees * PI / 180).toFloat()
    private val y = -cos(degrees * PI / 180).toFloat()

    override fun createShader(size: Size): Shader {
        val half = (abs(size.width * x) + abs(size.height * y)) / 2
        val middle = Offset(size.width / 2, size.height / 2)
        return LinearGradientShader(
            from = middle - Offset(x, y) * half,
            to = middle + Offset(x, y) * half,
            colors = stops.map { it.second },
            colorStops = stops.map { it.first },
        )
    }
}
