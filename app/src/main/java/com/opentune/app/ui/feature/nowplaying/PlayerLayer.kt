package com.opentune.app.ui.feature.nowplaying

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * The player as a layer over the app. Opening, the dock's small cover grows into the player's: the
 * whole player is drawn scaled down so that its cover lies exactly on the dock's ([from], in root
 * coordinates), clipped to that cover, and both open out together as [sheet] goes from 0 to 1.
 * With less motion it fades instead. Back shrinks it with the gesture, then closes it.
 */
@Composable
fun PlayerLayer(
    sheet: PlayerSheetState,
    from: () -> Rect?,
    content: @Composable () -> Unit,
) {
    val effects = OpenTuneTheme.effects
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        // The dock's square cover grows into the middle square of the player's cover: the full-width
        // cover is cut from the same picture around that square (at the start edge when turned).
        val turned = maxWidth > maxHeight
        val side = with(density) {
            (if (turned) landscapeCoverSide(maxWidth, maxHeight) else playerMetrics(maxWidth, maxHeight, fontScale).coverHeight).toPx()
        }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val thumbFrom = rememberUpdatedState(from)
        LaunchedEffect(sheet, height) {
            snapshotFlow { thumbFrom.value()?.top }.collect { sheet.travel = (it ?: height * TRAVEL).coerceAtLeast(1f) }
        }
        val radius = with(density) { ThumbCorner.toPx() }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val progress = sheet.progress
                if (effects.lessMotion) {
                    alpha = progress
                    return@graphicsLayer
                }
                val thumb = thumbFrom.value() ?: Rect(width / 2f - radius * 2, height - radius * 8, width / 2f + radius * 2, height - radius * 4)
                val coverLeft = when {
                    !turned -> (width - side) / 2f
                    rtl -> width - side
                    else -> 0f
                }
                val start = thumb.width / side
                val scale = lerp(start, 1f, progress)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
                translationX = lerp(thumb.left - start * coverLeft, 0f, progress)
                translationY = lerp(thumb.top, 0f, progress)
                clip = true
                shape = ClipTo(
                    Rect(lerp(coverLeft, 0f, progress), 0f, lerp(coverLeft + side, width, progress), lerp(side, height, progress)),
                    lerp(radius / start, 0f, progress),
                )
            },
        ) { content() }
    }

    PredictiveBackHandler(enabled = sheet.isOpen) { gesture ->
        try {
            gesture.collect { event -> if (!effects.lessMotion) sheet.preview(event.progress) }
            sheet.close(effects)
        } catch (cancelled: CancellationException) {
            scope.launch { sheet.open(effects) }
            throw cancelled
        }
    }
    PlayerStatusBarIcons(sheet)
}

/**
 * While the player covers the screen, the status bar's icons are white: they lie on the darkened top
 * of the cover. The lyrics and the open queue lie on the cover's light instead, which is pale in the
 * light theme.
 */
@Composable
private fun PlayerStatusBarIcons(sheet: PlayerSheetState) {
    val over by remember(sheet) { derivedStateOf { sheet.progress > 0.5f } }
    val onPaleLight = (sheet.lyricsOpen || sheet.queueOpen) && !OpenTuneTheme.colors.isDark
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    DisposableEffect(over, onPaleLight, window, view) {
        val bars = WindowCompat.getInsetsController(window, view)
        val before = bars.isAppearanceLightStatusBars
        if (over) bars.isAppearanceLightStatusBars = onPaleLight
        onDispose { bars.isAppearanceLightStatusBars = before }
    }
}

/** A rounded rectangle in the layer's own (unscaled) coordinates. */
private class ClipTo(private val rect: Rect, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(rect, CornerRadius(corner)))
}

/** The dock's cover corners, kept while it grows. */
private val ThumbCorner = 13.dp

/** Without a dock to start from, the player rises from this far down the screen. */
private const val TRAVEL = 0.85f
