package com.opentune.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.opentune.app.R

/**
 * Melofy's text styles, all in Mona Sans. The number of lines each style may take is in its comment,
 * because a [TextStyle] can't hold it. Song, artist and album names go through [SongText].
 */
object OpenTuneType {
    /** A song or screen at its largest. Two lines. */
    val Hero = mona(size = 36f, line = 38f, weight = 690, width = 108f, spacing = -0.035f)

    /** The song in the player. One line. */
    val Title = mona(size = 28f, line = 31f, weight = 670, width = 106f, spacing = -0.028f)

    /** A lyric line, as many lines as it needs. */
    val Lyric = mona(size = 30f, line = 35f, weight = 680, width = 100f, spacing = -0.026f)

    /** A heading inside a screen. One line. */
    val Section = mona(size = 20f, line = 24f, weight = 640, width = 100f, spacing = -0.014f)

    /** A shelf or section of Home and Explore: larger than [Section], so a long page has clear steps. One line. */
    val Shelf = mona(size = 22f, line = 27f, weight = 660, width = 105f, spacing = -0.02f)

    /** A song in a list. One line. */
    val Song = mona(size = 16f, line = 21f, weight = 600)

    /** Sentences: messages, explanations. */
    val Body = mona(size = 17f, line = 24f, weight = 450)

    /** An artist, or a song's details. One line. */
    val Artist = mona(size = 14.5f, line = 20f, weight = 450)

    /** Labels and times. Digits share one width, so a running time doesn't jitter. One line. */
    val Label = mona(size = 13f, line = 16f, weight = 560).copy(fontFeatureSettings = "tnum")

    /** The label of the tab in use. */
    val LabelChosen = mona(size = 13f, line = 16f, weight = 680)

    /** A tab in the dock, and the tab in use. One line. */
    val Tab = mona(size = 12f, line = 15f, weight = 540, width = 102f)
    val TabChosen = mona(size = 12f, line = 15f, weight = 660, width = 102f)

    /** A short message over the screen. Three lines. */
    val Message = mona(size = 15f, line = 20f, weight = 560)

    /** The words in the search field. One line. */
    val Field = mona(size = 18f, line = 24f, weight = 560)

    /** The first result, beside its large cover. Two lines. */
    val TopResult = mona(size = 25f, line = 29f, weight = 670, width = 106f, spacing = -0.024f)

    /** The artist of the first result. One line. */
    val TopArtist = mona(size = 16f, line = 21f, weight = 450)

    /** The song's name in the player, small beside its cover. One line, two with large text. */
    val PlayerTitle = mona(size = 21f, line = 26f, weight = 660, width = 104f, spacing = -0.02f)

    /** The artist under the player's title. One line. */
    val PlayerArtist = mona(size = 16.5f, line = 22f, weight = 450)

    /** The line being sung above the player's seek bar, and where the queue was started from. One line. */
    val PlayerLine = mona(size = 15f, line = 20f, weight = 540)

    /** The seek bar's times and the device under the player. Digits share one width. One line. */
    val PlayerSmall = mona(size = 12f, line = 15f, weight = 560).copy(fontFeatureSettings = "tnum")

    /** A recent search. One line. */
    val Recent = mona(size = 17f, line = 22f, weight = 520)

    /** A suggestion: the letters typed, then the rest, which stands out. One line. */
    val SuggestionTyped = mona(size = 18f, line = 24f, weight = 460)
    val SuggestionRest = mona(size = 18f, line = 24f, weight = 680)

    /** The main button of a screen. */
    val Action = mona(size = 16f, line = 20f, weight = 640)

    /** A smaller button with words. */
    val Chip = mona(size = 15f, line = 20f, weight = 550)
}

@OptIn(ExperimentalTextApi::class)
private fun mona(
    size: Float,
    line: Float,
    weight: Int,
    width: Float = 100f,
    spacing: Float = 0f,
): TextStyle {
    val font = Font(
        resId = R.font.mona_sans,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(
            FontVariation.weight(weight),
            FontVariation.width(width),
        ),
    )
    return TextStyle(
        fontFamily = FontFamily(font),
        fontWeight = FontWeight(weight),
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = spacing.em,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        ),
    )
}

/** The same styles in Material's slots, for the Material components the app uses. */
internal val MaterialTypography = Typography(
    displayLarge = OpenTuneType.Hero,
    displayMedium = OpenTuneType.Hero,
    displaySmall = OpenTuneType.Hero,
    headlineLarge = OpenTuneType.Hero,
    headlineMedium = OpenTuneType.Title,
    headlineSmall = OpenTuneType.Title,
    titleLarge = OpenTuneType.Section,
    titleMedium = OpenTuneType.Song,
    titleSmall = OpenTuneType.Song,
    bodyLarge = OpenTuneType.Body,
    bodyMedium = OpenTuneType.Artist,
    bodySmall = OpenTuneType.Artist,
    labelLarge = OpenTuneType.Label,
    labelMedium = OpenTuneType.Label,
    labelSmall = OpenTuneType.Label,
)
