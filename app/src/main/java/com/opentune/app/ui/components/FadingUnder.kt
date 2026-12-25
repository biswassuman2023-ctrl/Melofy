package com.opentune.app.ui.components

import android.os.Build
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
 * above the dock), content that scrolls down fades out too. Where the dock's glass blurs what lies
 * behind it (Android 12 and later) the content goes on beneath it and is gone at its lower edge, so
 * the glass has something to show. Elsewhere it is gone just inside the dock, because no heading or
 * row should be half read through a tint.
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
            val beneath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dockTop > LeastDock.toPx()
            val top = (size.height - dockTop - (if (beneath) 0f else FadeAbove.toPx())).coerceAtLeast(0f)
            val goneAt = (size.height - if (beneath) dockTop * BELOW_THE_DOCK else dockTop - FadeInto.toPx()).coerceIn(top + 1f, size.height)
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

/** What lies below the dock, as a part of all that lies below its top. */
private const val BELOW_THE_DOCK = 0.2f

/** Lower than any dock: what is asked for here is only a soft edge. */
private val LeastDock = 48.dp

/** …and is gone this far inside it. */
private val FadeInto = 8.dp
