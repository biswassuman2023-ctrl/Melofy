package com.opentune.app.ui.theme

import androidx.compose.ui.unit.dp

/** Distances between things. */
object Space {
    val XSmall = 4.dp
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 16.dp
    val XLarge = 24.dp
    val XXLarge = 32.dp
    val Huge = 48.dp

    /** From the side of the screen to content, and to glass panels. */
    val ScreenEdge = 24.dp
    val GlassEdge = 14.dp
}

/** Corner radii. */
object Corner {
    val Thumb = 10.dp
    val Cover = 14.dp
    val Slab = 26.dp
    val Dock = 38.dp
    val Panel = 44.dp
}

/** Sizes of controls and rows. */
object ControlSize {
    /** The smallest thing a finger may be asked to hit, and the least space between two of them. */
    val Touch = 48.dp
    val TouchGap = 8.dp
    val Skip = 60.dp
    val Play = 76.dp
    val Icon = 24.dp
    val TransportIcon = 36.dp
    val Row = 68.dp
}
