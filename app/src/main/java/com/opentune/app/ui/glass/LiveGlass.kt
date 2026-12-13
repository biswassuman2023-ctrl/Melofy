package com.opentune.app.ui.glass

import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.theme.OpenTuneColors

/** A [LiveBackdrop] to give both to [liveBackdrop] and to the panel in front of it. */
@Composable
fun rememberLiveBackdrop(): LiveBackdrop {
    val content = rememberGraphicsLayer()
    return remember(content) { LiveBackdrop(content) }
}

/** Marks what is drawn here as lying behind a glass panel. The panel itself must not be inside it. */
fun Modifier.liveBackdrop(backdrop: LiveBackdrop): Modifier =
    onGloballyPositioned { backdrop.place = it }
        .drawWithContent {
            backdrop.content.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.content)
        }

/** Draws the part of [backdrop] behind a panel, blurred, and keeps it up to date while it moves. */
@Composable
internal fun Modifier.liveGlass(backdrop: LiveBackdrop, colors: OpenTuneColors): Modifier {
    val blurred = rememberGraphicsLayer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val view = LocalView.current
    var offset by remember(backdrop) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    val blurs = remember(density) {
        val radius = with(density) { BlurRadius.toPx() }
        listOf(radius, radius + 0.01f).map { BlurEffect(it, it, TileMode.Clamp) }
    }
    DisposableEffect(backdrop, blurred, blurs, view, density, direction) {
        blurred.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(FROST_SATURATION) })
        // Content that scrolls is moved without being drawn again, so the blur isn't told. It is
        // refreshed with every frame the window draws, and asks for no frames of its own. Android
        // keeps the last blurred picture for as long as the effect stays the same, so it changes too.
        var frame = 0
        val refresh = ViewTreeObserver.OnPreDrawListener {
            if (size != IntSize.Zero) {
                blurred.renderEffect = blurs[frame++ % blurs.size]
                blurred.record(density, direction, size) {
                    translate(-offset.x, -offset.y) { drawLayer(backdrop.content) }
                }
            }
            true
        }
        view.viewTreeObserver.addOnPreDrawListener(refresh)
        onDispose { view.viewTreeObserver.removeOnPreDrawListener(refresh) }
    }
    return onGloballyPositioned {
        offset = backdrop.offsetOf(it)
        size = it.size
    }.drawBehind {
        limitBrightness(colors) { drawLayer(blurred) }
    }
}

/** Android's blur reaches a little over half as far as its number says; this is the design's 26. */
private val BlurRadius = 45.dp
