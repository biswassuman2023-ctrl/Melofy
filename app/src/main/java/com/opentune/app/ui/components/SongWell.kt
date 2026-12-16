package com.opentune.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme

/**
 * The songs of a list share one quiet well, so they read as one surface rather than a stack of
 * cards: a little lighter than what lies behind it in the dark theme, a little deeper in the
 * light one, so it shows on a plain background as on a cover's light. It has no edge, and no line between its rows. Each row draws its own part, rounded at
 * the ends like the featured slab.
 */
@Composable
internal fun Modifier.inWell(index: Int, count: Int): Modifier {
    val colors = OpenTuneTheme.colors
    val fill = colors.text.copy(alpha = if (colors.isDark) WELL_DARK else WELL_LIGHT)
    val top = if (index == 0) Corner.Slab else 0.dp
    val bottom = if (index == count - 1) Corner.Slab else 0.dp
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    return background(fill, shape).padding(
        start = WellInset,
        end = WellInset / 2,
        top = if (index == 0) WellEnds else 0.dp,
        bottom = if (index == count - 1) WellEnds else 0.dp,
    )
}

/** Where on the screen this is, for a menu opened from it. */
internal fun LayoutCoordinates.boundsOnScreen(): Rect = Rect(positionOnScreen(), size.toSize())

internal val WellInset = 12.dp
private val WellEnds = 6.dp
private const val WELL_DARK = 0.055f
private const val WELL_LIGHT = 0.045f

/** Where the result was last laid out, for the menu to open beside it. Not state: nothing redraws. */
internal class Anchor {
    var bounds: Rect? = null
}
