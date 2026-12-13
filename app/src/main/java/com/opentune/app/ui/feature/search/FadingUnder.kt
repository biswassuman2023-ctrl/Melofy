package com.opentune.app.ui.feature.search

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp

/**
 * Content that scrolls up fades out between [clear] and [gone]: from below the field to its
 * middle, so nothing is cut sharply at its edge, and nothing is seen behind the status bar.
 */
internal fun Modifier.fadingUnder(gone: Dp, clear: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val end = clear.toPx()
        drawRect(
            brush = Brush.verticalGradient(0f to Color.Transparent, gone.toPx() / end to Color.Transparent, 1f to Color.Black, endY = end),
            size = Size(size.width, end),
            blendMode = BlendMode.DstIn,
        )
    }
