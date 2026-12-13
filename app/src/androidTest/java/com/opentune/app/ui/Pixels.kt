package com.opentune.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import kotlin.math.abs
import org.junit.Assert.assertTrue

/** The colour on screen at ([x], [y]), each a part of the way across or down from 0 to 1. */
fun SemanticsNodeInteraction.colorAt(x: Float, y: Float): Color =
    capture().toPixelMap().run { this[((width - 1) * x).toInt(), ((height - 1) * y).toInt()] }

/** Compose allows a frame 2 seconds, which the first blurred one can exceed on a slow emulator. */
private fun SemanticsNodeInteraction.capture(tries: Int = 4): ImageBitmap = try {
    captureToImage()
} catch (slow: ComposeTimeoutException) {
    if (tries == 1) throw slow
    capture(tries - 1)
}

fun assertNear(expected: Color, actual: Color, within: Float = 0.03f) = assertTrue(
    "$actual isn't close to $expected",
    abs(expected.red - actual.red) <= within &&
        abs(expected.green - actual.green) <= within &&
        abs(expected.blue - actual.blue) <= within,
)
