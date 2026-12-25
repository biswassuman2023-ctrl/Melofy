package com.opentune.app.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.opentune.app.ui.theme.OpenTuneColors

/** The lit rim of a panel, or a plain line round a solid one. The panel must be clipped to [shape]. */
internal fun Modifier.glassEdge(
    kind: GlassKind,
    look: GlassLook,
    shape: Shape,
    colors: OpenTuneColors,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val lines = edgeLines(kind, look, colors).map { (width, brush) ->
        // Half of each line lies outside the panel, where it is clipped away.
        Stroke(2 * width.toPx()) to brush
    }
    onDrawWithContent {
        drawContent()
        lines.forEach { (line, brush) -> drawOutline(outline, brush, style = line) }
    }
}

/** The lines round a panel and how wide they are, back to front. */
private fun CacheDrawScope.edgeLines(
    kind: GlassKind,
    look: GlassLook,
    colors: OpenTuneColors,
): List<Pair<Dp, Brush>> {
    if (look == GlassLook.SOLID) return listOf(1.dp to SolidColor(colors.solidEdge))
    if (kind == GlassKind.SMOKE) return listOf(0.75.dp to smokeRim(colors).brush())
    val lit = rim(colors).brush()
    if (kind == GlassKind.SLAB) return listOf(3.dp to slabGlow(colors).brush(), 1.dp to lit)
    val depth = 2.2.dp
    val lightFromAbove = Brush.verticalGradient(listOf(white(0.28f), white(0f)), endY = depth.toPx() * 1.5f)
    return listOf(depth to lightFromAbove, 1.2.dp to lit)
}

/** The soft shadow of a panel. None of it is drawn under the panel, where it would show through. */
@Composable
internal fun GlassShadow(shape: Shape, color: Color, below: Dp, modifier: Modifier = Modifier) {
    val shadow = Shadow(radius = 40.dp, color = color, spread = (-8).dp, offset = DpOffset(0.dp, below))
    Box(modifier.roomForShadow().onlyOutside(shape).dropShadow(shape, shadow))
}

/**
 * Gives the shadow a layer of its own that it fits into. Before Android 9, clipping as
 * [onlyOutside] does also cuts off whatever lies outside the layer: the shadow of a panel in a
 * list would end at the edge of its row.
 */
private fun Modifier.roomForShadow(): Modifier = layout { measurable, constraints ->
    val room = 2 * ShadowReach.roundToPx()
    val larger = measurable.measure(constraints.offset(room, room))
    layout(larger.width - room, larger.height - room) { larger.placeWithLayer(-room / 2, -room / 2) }
}.padding(ShadowReach)

private fun Modifier.onlyOutside(shape: Shape): Modifier = drawWithCache {
    val inside = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    onDrawWithContent { clipPath(inside, ClipOp.Difference) { this@onDrawWithContent.drawContent() } }
}

/** More than any shadow here is wide: its radius and how far below the panel it lies. */
private val ShadowReach = 72.dp
