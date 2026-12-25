package com.opentune.app.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.opentune.app.R

/**
 * Melofy's text styles, all in Inter's display cut. One scale, chosen by the maintainer after
 * BitChord's: 10, 12, 14, 16, 20, 22 and 34, large names bold, headings semibold, what can be pressed
 * or is a name medium, the rest regular. Large text is set tighter, small text a little wider.
 * Inter's accented capitals are tall: no line is less than 1.33 times its size.
 * The number of lines each style may take is in its comment, because a [TextStyle] can't hold it.
 * Song, artist and album names go through [SongText].
 */
object OpenTuneType {
    /** A screen's name, or a question that fills one. Two lines. */
    val Hero = inter(size = 34f, line = 46f, weight = BOLD, spacing = -0.5f)

    /** The name of a page. One line. */
    val Title = inter(size = 22f, line = 30f, weight = SEMIBOLD, spacing = -0.25f)

    /** Home's greeting: a quiet hello, not a headline. One line. */
    val Greeting = inter(size = 22f, line = 30f, weight = SEMIBOLD, spacing = -0.25f)

    /** A lyric line, as many lines as it needs. */
    val Lyric = inter(size = 34f, line = 46f, weight = BOLD, spacing = -0.4f)

    /** A heading inside a screen. One line. */
    val Section = inter(size = 20f, line = 27f, weight = SEMIBOLD, spacing = -0.2f)

    /** A shelf or section of Home and Explore: larger than [Section], so a long page has clear steps. One line. */
    val Shelf = inter(size = 20f, line = 27f, weight = SEMIBOLD, spacing = -0.2f)

    /** A song in a list. One line. */
    val Song = inter(size = 16f, line = 22f, weight = MEDIUM, spacing = 0.05f)

    /** Sentences: messages, explanations. */
    val Body = inter(size = 16f, line = 23f, weight = REGULAR, spacing = 0.2f)

    /** An artist, or a song's details. One line. */
    val Artist = inter(size = 14f, line = 19f, weight = REGULAR, spacing = 0.3f)

    /** Labels and times. Digits share one width, so a running time doesn't jitter. One line. */
    val Label = inter(size = 12f, line = 16f, weight = MEDIUM, spacing = 0.25f).copy(fontFeatureSettings = "tnum")

    /** The label of the choice in use. */
    val LabelChosen = inter(size = 12f, line = 16f, weight = SEMIBOLD, spacing = 0.25f)

    /** A tab in the dock. It keeps its weight when chosen, so nothing in the bar shifts. One line. */
    val Tab = inter(size = 10f, line = 14f, weight = MEDIUM, spacing = 0.5f)

    /** A short message over the screen. Three lines. */
    val Message = inter(size = 14f, line = 20f, weight = MEDIUM, spacing = 0.3f)

    /** The words in the search field. One line. */
    val Field = inter(size = 16f, line = 22f, weight = REGULAR, spacing = 0.2f)

    /** The first result, beside its large cover. Two lines. */
    val TopResult = inter(size = 22f, line = 30f, weight = SEMIBOLD, spacing = -0.25f)

    /** The artist of the first result. One line. */
    val TopArtist = inter(size = 16f, line = 22f, weight = REGULAR, spacing = 0.2f)

    /** The song's name in the player, small beside its cover. One line, two with large text. */
    val PlayerTitle = inter(size = 20f, line = 27f, weight = SEMIBOLD, spacing = -0.2f)

    /** The artist under the player's title. One line. */
    val PlayerArtist = inter(size = 20f, line = 27f, weight = REGULAR, spacing = -0.2f)

    /** The line being sung above the player's seek bar, and where the queue was started from. One line. */
    val PlayerLine = inter(size = 16f, line = 22f, weight = MEDIUM, spacing = 0.05f)

    /** The seek bar's times and the device under the player. Digits share one width. One line. */
    val PlayerSmall = inter(size = 12f, line = 16f, weight = MEDIUM, spacing = 0.25f).copy(fontFeatureSettings = "tnum")

    /** A recent search. One line. */
    val Recent = inter(size = 16f, line = 22f, weight = REGULAR, spacing = 0.2f)

    /** A suggestion: the letters typed, then the rest, which stands out. One line. */
    val SuggestionTyped = inter(size = 16f, line = 22f, weight = REGULAR, spacing = 0.2f)
    val SuggestionRest = inter(size = 16f, line = 22f, weight = SEMIBOLD, spacing = 0.2f)

    /** The main button of a screen. */
    val Action = inter(size = 16f, line = 22f, weight = MEDIUM, spacing = 0.05f)

    /** A smaller button with words. */
    val Chip = inter(size = 14f, line = 20f, weight = MEDIUM, spacing = 0.3f)
}

private const val REGULAR = 400
private const val MEDIUM = 500
private const val SEMIBOLD = 600
private const val BOLD = 700

/** Inter in one [weight], always in its display cut. [size], [line] and [spacing] are in sp. */
@OptIn(ExperimentalTextApi::class)
private fun inter(size: Float, line: Float, weight: Int, spacing: Float = 0f): TextStyle {
    val font = Font(
        resId = R.font.inter,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(
            FontVariation.weight(weight),
            FontVariation.Setting("opsz", DISPLAY_CUT),
        ),
    )
    return TextStyle(
        fontFamily = FontFamily(font),
        fontWeight = FontWeight(weight),
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = spacing.sp,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        ),
    )
}

/** Where Inter's drawings are the finest and closest. */
private const val DISPLAY_CUT = 32f
