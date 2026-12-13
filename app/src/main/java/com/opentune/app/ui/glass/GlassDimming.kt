package com.opentune.app.ui.glass

import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.opentune.app.ui.theme.OpenTuneColors

/**
 * Keeps text readable: a white cover beneath dark glass is dimmed, not shown as it is. It is done
 * with a colour filter because Android 8 can't draw with [BlendMode.Darken], and shows flat grey.
 */
internal inline fun DrawScope.limitBrightness(colors: OpenTuneColors, behind: DrawScope.() -> Unit) {
    if (!colors.isDark) return behind()
    drawContext.canvas.saveLayer(size.toRect(), Dimming)
    behind()
    drawContext.canvas.restore()
}

internal val Dimming = Paint().apply { colorFilter = ColorFilter.tint(BrightestBehindFrost, BlendMode.Darken) }
