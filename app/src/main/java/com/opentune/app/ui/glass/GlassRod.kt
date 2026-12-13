package com.opentune.app.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.roundToInt

/**
 * A rod of glass, lit as far as the song has played: [progress] is from 0 to 1. Time runs from left
 * to right in every language, as it does in other players.
 */
@Composable
fun GlassRod(progress: () -> Float, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    LeftToRight {
        Box(modifier.fillMaxWidth().height(RodHeight)) {
            GlassSurface(GlassKind.ROD, CircleShape, Modifier.matchParentSize()) { }
            // Over the glass, not in it, so that its glow reaches past the rod.
            Box(Modifier.matchParentSize().padding(RodInset)) {
                Light(
                    progress = progress,
                    colors = colors,
                    Shadow(radius = 22.dp, color = colors.light.copy(alpha = 0.6f), spread = 2.dp),
                    Shadow(radius = 34.dp, color = colors.light.copy(alpha = 0.34f), spread = 6.dp, offset = DpOffset(0.dp, 12.dp)),
                )
            }
        }
    }
}

/** The same without the glass, for the dock: a thin line of light. */
@Composable
fun ThinRod(progress: () -> Float, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    LeftToRight {
        Box(
            modifier.fillMaxWidth().height(ThinHeight).background(colors.hairline, CircleShape).padding(vertical = 1.dp),
        ) {
            Light(progress, colors, Shadow(radius = 10.dp, color = colors.light.copy(alpha = 0.7f)))
        }
    }
}

@Composable
private fun LeftToRight(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

@Composable
private fun Light(progress: () -> Float, colors: OpenTuneColors, vararg glow: Shadow) {
    val shadows = if (colors.isDark) glow.toList() else emptyList()
    Box(
        Modifier
            .layout { measurable, constraints ->
                val width = (constraints.maxWidth * progress().coerceIn(0f, 1f)).roundToInt()
                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(width, placeable.height) { placeable.place(0, 0) }
            }
            .fillMaxHeight()
            .then(shadows.fold(Modifier as Modifier) { all, shadow -> all.dropShadow(CircleShape, shadow) })
            .background(lightBrush(colors), CircleShape),
    )
}

private fun lightBrush(colors: OpenTuneColors): Brush = Brush.verticalGradient(
    if (colors.isDark) {
        listOf(Color.White, lerp(Color.White, colors.light, 0.55f))
    } else {
        listOf(lerp(colors.action, colors.light, 0.6f), colors.action)
    },
)

private val RodHeight = 20.dp
private val RodInset = 4.dp
private val ThinHeight = 6.dp
