package com.opentune.app.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme

/**
 * A panel of Melofy's glass, or of solid colour when the user or the phone asks for that. It must
 * never lie on another glass panel.
 */
@Composable
fun GlassSurface(
    kind: GlassKind,
    shape: Shape,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = LocalBackdrop.current,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = OpenTuneTheme.colors
    val look = glassLook(kind, backdrop, OpenTuneTheme.effects)
    val washes = remember(kind, look, colors) { washes(kind, look, colors).map { it.brush() } }
    val frosted = kind == GlassKind.FROST && (look == GlassLook.STILL || look == GlassLook.LIVE)
    Box(modifier, propagateMinConstraints = true) {
        when (kind) {
            GlassKind.FROST, GlassKind.SMOKE -> GlassShadow(shape, colors.shade, below = 16.dp, Modifier.matchParentSize())
            GlassKind.SLAB -> GlassShadow(shape, colors.shade, below = 22.dp, Modifier.matchParentSize())
            GlassKind.LENS, GlassKind.ROD -> Unit
        }
        Box(
            Modifier
                .matchParentSize()
                .clip(shape)
                .showThrough(backdrop, look, colors)
                .drawBehind { drawWashes(washes, glow = frosted) }
                .glassEdge(kind, look, shape, colors),
        )
        val onGlass = if (kind == GlassKind.LENS && look != GlassLook.SOLID) Color.White else colors.text
        CompositionLocalProvider(LocalContentColor provides onGlass) {
            Box(Modifier.clip(shape), contentAlignment, content = content)
        }
    }
}

/** What shows through the panel. */
@Composable
private fun Modifier.showThrough(backdrop: Backdrop?, look: GlassLook, colors: OpenTuneColors): Modifier = when {
    look == GlassLook.STILL && backdrop is StillBackdrop -> stillGlass(backdrop, colors)
    look == GlassLook.LIVE && backdrop is LiveBackdrop -> liveGlass(backdrop, colors)
    look == GlassLook.LIVE && backdrop is SharedBlur -> sharedGlass(backdrop, colors)
    else -> this
}

@Composable
private fun Modifier.stillGlass(backdrop: StillBackdrop, colors: OpenTuneColors): Modifier {
    var offset by remember(backdrop) { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { offset = backdrop.offsetOf(it) }
        .drawBehind {
            val whole = backdrop.place?.takeIf { it.isAttached }?.size?.toSize() ?: return@drawBehind
            limitBrightness(colors) {
                translate(-offset.x, -offset.y) { backdrop.draw(this, whole, FROST_SATURATION) }
            }
        }
}

private fun DrawScope.drawWashes(washes: List<Brush>, glow: Boolean) {
    washes.forEach { drawRect(it) }
    if (!glow || size.minDimension <= 0f) return
    val corner = Offset(size.width * 0.18f, 0f)
    val reach = size.height * GLOW_REACH
    scale(scaleX = size.width * 0.7f / reach, scaleY = 1f, pivot = corner) {
        drawCircle(Brush.radialGradient(listOf(white(FROST_GLOW), white(0f)), corner, reach), reach, corner)
    }
}

/** How far down a frosted panel its highlight reaches, as a part of the panel's height. */
internal const val GLOW_REACH = 0.46f

internal val BrightestBehindFrost = Color(0.33f, 0.33f, 0.33f)
