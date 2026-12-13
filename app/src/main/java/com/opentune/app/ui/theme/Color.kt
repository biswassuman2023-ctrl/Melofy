package com.opentune.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.opentune.app.ui.light.CoverColours
import com.opentune.app.ui.light.Oklch
import kotlin.math.min

/**
 * Melofy's colours. The current song's cover tints them; without one they are neutral. Screens read
 * them through `OpenTuneTheme.colors` and never write a colour of their own.
 */
@Immutable
data class OpenTuneColors(
    val isDark: Boolean,
    /** Titles, controls and everything that must be read. */
    val text: Color,
    /** Artists, times and other supporting text. Still at least 4.5:1. */
    val textSecondary: Color,
    /** The background, and its deeper end. */
    val field: Color,
    val fieldDeep: Color,
    /** The cover's own light: progress, glow. Never text. */
    val light: Color,
    /** The two colours of a glass edge. */
    val rimA: Color,
    val rimB: Color,
    /** The one solid button on a screen: play. */
    val action: Color,
    val onAction: Color,
    val hairline: Color,
    val shade: Color,
    /** Panels when glass is switched off, and their edge. */
    val solid: Color,
    val solidEdge: Color,
    val error: Color,
    val warning: Color,
)

/** The colours for a theme and, when a song is loaded, the light of its cover. */
fun openTuneColors(isDark: Boolean, cover: CoverColours? = null): OpenTuneColors {
    val light = cover ?: CoverColours(hue = NEUTRAL_HUE, chroma = 0f)
    val hasCover = cover != null
    return if (isDark) darkColors(light, hasCover) else lightColors(light, hasCover)
}

/** The colours part of the way from [start] to [stop], which are for the same theme. */
internal fun lerp(start: OpenTuneColors, stop: OpenTuneColors, fraction: Float): OpenTuneColors {
    fun mix(pick: (OpenTuneColors) -> Color) = lerp(pick(start), pick(stop), fraction)
    return OpenTuneColors(
        isDark = stop.isDark,
        text = mix { it.text },
        textSecondary = mix { it.textSecondary },
        field = mix { it.field },
        fieldDeep = mix { it.fieldDeep },
        light = mix { it.light },
        rimA = mix { it.rimA },
        rimB = mix { it.rimB },
        action = mix { it.action },
        onAction = mix { it.onAction },
        hairline = mix { it.hairline },
        shade = mix { it.shade },
        solid = mix { it.solid },
        solidEdge = mix { it.solidEdge },
        error = mix { it.error },
        warning = mix { it.warning },
    )
}

private fun darkColors(cover: CoverColours, hasCover: Boolean): OpenTuneColors {
    val fieldChroma = min(cover.strength, FIELD_CHROMA)
    fun tint(lightness: Float, chroma: Float) = Oklch(lightness, chroma, cover.hue).toColor()
    return OpenTuneColors(
        isDark = true,
        text = Color.White,
        textSecondary = Color.White.copy(alpha = 0.78f),
        field = if (hasCover) tint(0.23f, fieldChroma) else Color(0xFF0E0D10),
        fieldDeep = tint(0.13f, fieldChroma * 0.5f),
        light = tint(0.86f, min(cover.strength, LIGHT_CHROMA)),
        rimA = cover.rimA(),
        rimB = cover.rimB(),
        action = Color.White,
        onAction = Color(0xFF121014),
        hairline = Color.White.copy(alpha = 0.14f),
        shade = Color.Black.copy(alpha = 0.45f),
        solid = tint(0.27f, fieldChroma * 0.8f),
        solidEdge = Color.White.copy(alpha = SOLID_EDGE),
        error = Color(0xFFFFA9A2),
        warning = Color(0xFFF2CC7A),
    )
}

private fun lightColors(cover: CoverColours, hasCover: Boolean): OpenTuneColors {
    val fieldChroma = min(cover.strength, FIELD_CHROMA)
    fun tint(lightness: Float, chroma: Float) = Oklch(lightness, chroma, cover.hue).toColor()
    val text = tint(0.20f, 0.02f)
    return OpenTuneColors(
        isDark = false,
        text = text,
        textSecondary = tint(0.32f, 0.03f),
        field = if (hasCover) tint(0.96f, fieldChroma * 0.35f) else Color(0xFFF5F3F1),
        fieldDeep = tint(0.94f, fieldChroma * 0.5f),
        light = tint(0.45f, min(cover.strength, LIGHT_CHROMA)),
        rimA = cover.rimA().copy(alpha = LIGHT_RIM),
        rimB = cover.rimB().copy(alpha = LIGHT_RIM),
        action = tint(0.20f, 0.03f),
        onAction = Color.White,
        hairline = text.copy(alpha = 0.14f),
        shade = tint(0.30f, min(cover.strength, SHADE_CHROMA)).copy(alpha = 0.24f),
        solid = tint(0.985f, 0.008f),
        solidEdge = text.copy(alpha = SOLID_EDGE),
        error = Color(0xFF9B1F1D),
        warning = Color(0xFF724D0B),
    )
}

private fun CoverColours.rimA() = Oklch(0.90f, min(strength * 0.9f, 0.10f), rimHue).toColor()

private fun CoverColours.rimB() = Oklch(0.82f, if (strength > 0f) 0.15f else 0f, hue).toColor()

/** A slightly warm hue, for the light theme's ink when no song is loaded. */
private const val NEUTRAL_HUE = 75f
private const val FIELD_CHROMA = 0.055f
private const val LIGHT_CHROMA = 0.11f
private const val SHADE_CHROMA = 0.06f
private const val LIGHT_RIM = 0.6f

/** The design says 45%, which on light panels is just under the 3:1 an edge needs (2.95). */
private const val SOLID_EDGE = 0.47f
