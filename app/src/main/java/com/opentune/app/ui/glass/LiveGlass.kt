package com.opentune.app.ui.glass

import android.os.Build
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme

/** A [LiveBackdrop] to give both to [liveBackdrop] and to the panel in front of it. */
@Composable
fun rememberLiveBackdrop(once: Boolean = false): LiveBackdrop {
    val content = rememberGraphicsLayer()
    return remember(content, once) { LiveBackdrop(content, once) }
}

/** Marks what is drawn here as lying behind a glass panel. The panel itself must not be inside it. While it isn't [needed] it costs nothing. */
fun Modifier.liveBackdrop(backdrop: LiveBackdrop, needed: () -> Boolean = { true }): Modifier =
    onGloballyPositioned { backdrop.place = it }
        .drawWithContent {
            if (!needed()) return@drawWithContent drawContent()
            backdrop.content.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.content)
        }

/** Draws the part of [backdrop] behind a panel, blurred, and keeps it up to date while it moves. */
@Composable
internal fun Modifier.liveGlass(backdrop: LiveBackdrop, colors: OpenTuneColors): Modifier {
    val place = remember(backdrop) { Placing() }
    val blurred = rememberBlurredCopy(backdrop, place)
    return onGloballyPositioned { place.at(backdrop, it) }
        .drawBehind { limitBrightness(colors) { drawLayer(blurred) } }
}

/**
 * Panels that lie close together, such as the dock's song, tabs and Search button, sharing one
 * blurred copy of what lies behind all of them: one blur however many panels there are, where each
 * would otherwise make its own. Inside it [LocalBackdrop] is that copy. Where nothing is blurred
 * live (before Android 12, solid panels, or no live backdrop) it changes nothing.
 */
@Composable
fun GlassGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val behind = LocalBackdrop.current
    if (behind !is LiveBackdrop || OpenTuneTheme.effects.solidPanels || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        Box(modifier) { content() }
        return
    }
    val place = remember(behind) { Placing() }
    val blurred = rememberBlurredCopy(behind, place)
    val shared = remember(blurred) { SharedBlur(blurred) }
    Box(
        modifier.onGloballyPositioned {
            shared.place = it
            place.at(behind, it)
        },
    ) {
        CompositionLocalProvider(LocalBackdrop provides shared, content = content)
    }
}

/** Draws the part of a group's shared blur that lies behind this panel. */
@Composable
internal fun Modifier.sharedGlass(shared: SharedBlur, colors: OpenTuneColors): Modifier {
    var offset by remember(shared) { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { offset = shared.offsetOf(it) }
        .drawBehind { limitBrightness(colors) { translate(-offset.x, -offset.y) { drawLayer(shared.layer) } } }
}

/** What lies behind a [GlassGroup], blurred once for all its panels. */
class SharedBlur internal constructor(internal val layer: GraphicsLayer) : Backdrop()

/** Where a blurred copy is taken from, and how large it is. */
private class Placing {
    var offset by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(IntSize.Zero)

    fun at(backdrop: Backdrop, coordinates: LayoutCoordinates) {
        offset = backdrop.offsetOf(coordinates)
        size = coordinates.size
    }
}

/** A blurred copy of the part of [backdrop] that [place] covers, refreshed with every frame the window draws. */
@Composable
private fun rememberBlurredCopy(backdrop: LiveBackdrop, place: Placing): GraphicsLayer {
    val blurred = rememberGraphicsLayer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val view = LocalView.current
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
        var blurredAt = Offset.Unspecified to IntSize.Zero
        var same = 0
        val refresh = ViewTreeObserver.OnPreDrawListener {
            val size = place.size
            val offset = place.offset
            same = if (blurredAt == offset to size) same + 1 else 0
            blurredAt = offset to size
            if (size != IntSize.Zero && !(backdrop.once && same > FRAMES_TO_SETTLE)) {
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
    return blurred
}

/** By then whatever lies behind has been recorded, even right after it was first needed. */
private const val FRAMES_TO_SETTLE = 4

/** Android's blur reaches a little over half as far as its number says; this is the design's 26. */
private val BlurRadius = 45.dp
