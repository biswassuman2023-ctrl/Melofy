package com.opentune.app.ui.theme

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.sp

/**
 * A song, artist or album name, in whatever script it is written. Mona Sans's tight spacing and
 * lines would break scripts it doesn't cover, so those get the phone's own font with room to breathe.
 */
@Composable
fun SongText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        overflow = TextOverflow.Ellipsis,
        maxLines = maxLines,
        style = remember(text, style) { style.forText(text) },
    )
}

/** This style, adjusted to the script [text] is written in. */
fun TextStyle.forText(text: String): TextStyle {
    val directed = copy(textDirection = TextDirection.Content)
    if (!needsSystemFont(text)) return directed
    return directed.copy(
        fontFamily = FontFamily.Default,
        letterSpacing = 0.sp,
        lineHeight = maxOf(lineHeight.value, fontSize.value * SYSTEM_FONT_LINE).sp,
    )
}

/**
 * True when [text] has a letter or accent Melofy's font isn't used for: any script but Latin, and
 * Vietnamese, whose stacked accents need taller lines. Digits, punctuation and emoji don't count.
 */
fun needsSystemFont(text: String): Boolean = text.codePoints().anyMatch { char ->
    when (Character.getType(char).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK ->
            char !in VARIATION_SELECTORS
        else -> Character.isLetter(char) && (char > LAST_LATIN || char in VIETNAMESE_HORNS)
    }
}

/** The end of Latin Extended-B: Vietnamese's own block and every other script come after it. */
private const val LAST_LATIN = 0x24F
private val VIETNAMESE_HORNS = setOf(0x1A0, 0x1A1, 0x1AF, 0x1B0)
private val VARIATION_SELECTORS = 0xFE00..0xFE0F
/** Below this, Thai's tallest accents reach just outside their line. */
private const val SYSTEM_FONT_LINE = 1.5f

@Preview(showBackground = true)
@Composable
private fun SongTextPreview() {
    OpenTuneTheme { SongText(text = "Stay for the Light", style = OpenTuneType.Title) }
}
