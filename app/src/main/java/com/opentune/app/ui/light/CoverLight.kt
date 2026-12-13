package com.opentune.app.ui.light

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap

/** Everything a song's cover gives the app: its colours, and a small blurred copy of itself. */
@Immutable
class CoverLight(
    val colours: CoverColours,
    /** The cover, blurred and a little more colourful. Small: it is always drawn stretched. */
    val picture: ImageBitmap,
    /** How bright the brightest and darkest parts of [picture] are: see [BlurredCover]. */
    val brightest: Float,
    val darkest: Float,
)
