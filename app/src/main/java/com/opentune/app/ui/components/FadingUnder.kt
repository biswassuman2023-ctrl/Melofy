package com.opentune.app.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.theme.Space

/**
 * Content that scrolls up fades out between [clear] and [gone]: from below the field to its
 * middle, so nothing is cut sharply at its edge, and nothing is seen behind the status bar.
 *
 * With [bottom], the screen's bottom padding (the dock, the navigation bar and the 24 dp kept clear
 * above the dock), content that scrolls down fades out too, from a little above the dock to just
 * inside it, so no heading or row is half seen through the dock or the gap in it.
 */
internal fun Modifier.fadingUnder(gone: Dp, clear: Dp, bottom: Dp = 0.dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val end = clear.toPx()
        drawRect(
            brush = Brush.verticalGradient(0f to Color.Transparent, gone.toPx() / end to Color.Transparent, 1f to Color.Black, endY = end),
            size = Size(size.width, end),
            blendMode = BlendMode.DstIn,
        )
        if (bottom > 0.dp) {
            val dockTop = (bottom - Space.XLarge).toPx()
            val top = (size.height - dockTop - FadeAbove.toPx()).coerceAtLeast(0f)
            val goneAt = (size.height - dockTop + FadeInto.toPx()).coerceIn(top + 1f, size.height)
            drawRect(
                brush = Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = top, endY = goneAt),
                topLeft = Offset(0f, top),
                size = Size(size.width, size.height - top),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/** Content starts to fade this far above the dock… */
private val FadeAbove = 20.dp

/** …and is gone this far inside it. */
private val FadeInto = 8.dp
