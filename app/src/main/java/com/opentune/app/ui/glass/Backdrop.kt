package com.opentune.app.ui.glass

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates

/** What lies behind a glass panel. */
@Stable
sealed class Backdrop {
    /** Where it is on screen, so a panel knows which part of it to show. */
    internal var place: LayoutCoordinates? = null

    /** Where [panel] is, measured from this backdrop's own corner. */
    internal fun offsetOf(panel: LayoutCoordinates): Offset {
        val behind = place ?: return Offset.Zero
        return if (behind.isAttached && panel.isAttached) behind.localPositionOf(panel, Offset.Zero) else Offset.Zero
    }
}

/**
 * Something already soft that doesn't scroll: a cover's light. A panel draws its own copy of it, so
 * this glass works on every version of Android and costs almost nothing.
 */
class StillBackdrop(
    /** Draws all of it at the given size, made so many times as colourful. */
    internal val draw: DrawScope.(size: Size, saturation: Float) -> Unit,
) : Backdrop()

/** Whatever moves behind the panel. It is blurred as it is drawn, on Android 12 and later. */
class LiveBackdrop internal constructor(
    internal val content: GraphicsLayer,
    /** Nothing behind the panel can be used while it is open, so it is blurred once and kept, not with every frame. */
    internal val once: Boolean = false,
) : Backdrop()

/** The [Backdrop] for glass panels here. Null where nothing suitable lies behind them. */
val LocalBackdrop = compositionLocalOf<Backdrop?> { null }
