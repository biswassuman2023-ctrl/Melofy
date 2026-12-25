package com.opentune.app.ui.feature.about

import androidx.annotation.FontRes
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
 * About's own letters, used nowhere else: Bitcount for the developer's name, the tagline and the
 * numbers of the build, Bricolage Grotesque for the panel's title.
 * Everything else is Melofy's Inter. All are open fonts, unchanged, with their licences beside them.
 */
internal object AboutType {
    val Developer = style(R.font.bitcount, size = 17f, line = 24f, weight = 560, spacing = 0f)
    val CreditName = style(R.font.bitcount, size = 36f, line = 44f, weight = 600, spacing = 0f)
    val PanelTitle = style(R.font.bricolage, size = 24f, line = 31f, weight = 700, spacing = -0.3f)
    val Tagline = style(R.font.bitcount, size = 22f, line = 27f, weight = 520, spacing = 0f)
    val Machine = style(R.font.bitcount, size = 20f, line = 26f, weight = 480, spacing = 0f)
}

@OptIn(ExperimentalTextApi::class)
private fun style(@FontRes font: Int, size: Float, line: Float, weight: Int, spacing: Float) = TextStyle(
    fontFamily = FontFamily(Font(font, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))),
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = spacing.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)
