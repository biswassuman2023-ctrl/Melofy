package com.opentune.app.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The four tabs side by side, inside the tab bar's capsule. The chosen tab's pill of light is one
 * piece that flows to the tab chosen: the edge that leads is quicker than the one that follows, so
 * it stretches a little on the way and settles without a bounce (at once with less motion). [lit]:
 * a song is playing, and the bar takes its cover's two colours as a faint light from the start
 * edge, and the pill a glow of its light colour.
 */
@Composable
fun DockTabs(selected: TopLevelDestination?, onSelect: (TopLevelDestination) -> Unit, lit: Boolean, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val effects = OpenTuneTheme.effects
    val tabs = TopLevelDestination.entries
    val index = selected?.let(tabs::indexOf) ?: -1
    // Where the pill's two edges stand, in tabs from the start; they rest there while nothing is chosen.
    val start = remember { Animatable(index.coerceAtLeast(0).toFloat()) }
    val end = remember { Animatable(index.coerceAtLeast(0).toFloat()) }
    LaunchedEffect(index, effects.lessMotion) {
        if (index < 0) return@LaunchedEffect
        val target = index.toFloat()
        if (effects.lessMotion) {
            start.snapTo(target)
            end.snapTo(target)
        } else {
            val forwards = target > (start.value + end.value) / 2
            launch { start.animateTo(target, if (forwards) FollowingEdge else LeadingEdge) }
            launch { end.animateTo(target, if (forwards) LeadingEdge else FollowingEdge) }
        }
    }
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                if (effects.solidPanels) return@drawBehind
                if (lit) drawCoverLight(colors)
                drawTopLine(if (colors.isDark) TOP_LINE_DARK else TOP_LINE_LIGHT)
            }
            .padding(BarInset),
    ) {
        if (index >= 0) {
            ChosenPill(lit, Modifier.betweenEdges(tabs.size, { min(start.value, end.value) }, { max(start.value, end.value) }))
        }
        Row(Modifier.fillMaxSize().selectableGroup()) {
            tabs.forEach { tab ->
                Tab(tab, tab == selected, { onSelect(tab) }, Modifier.weight(1f).fillMaxSize(), lit, drawsPill = false)
            }
        }
    }
}

@Composable
internal fun Tab(
    tab: TopLevelDestination,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    lit: Boolean = false,
    drawsPill: Boolean = true,
) {
    val quiet = OpenTuneTheme.colors.textSecondary
    val strong = OpenTuneTheme.colors.text
    // How far the tab is on its way to being chosen; read only while drawing.
    val chosen = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (OpenTuneTheme.effects.lessMotion) snap() else tween(TAB_CHANGE, easing = FastOutSlowInEasing),
        label = "tab",
    )
    Column(
        modifier = modifier
            .then(if (drawsPill) Modifier.chosenLight(selected, lit) else Modifier)
            .selectable(selected = selected, interactionSource = null, indication = TabPress, role = Role.Tab, onClick = onSelect),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TabIcon(tab, chosen = { chosen.value }, color = { lerp(quiet, strong, chosen.value) })
        Spacer(Modifier.height(Space.XSmall))
        LimitedTextSize {
            BasicText(
                text = stringResource(tab.labelRes),
                style = if (selected) OpenTuneType.TabChosen else OpenTuneType.Tab,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                color = { lerp(quiet, strong, chosen.value) },
            )
        }
    }
}

/** The outlined icon giving way to the solid one, which grows into its place. */
@Composable
private fun TabIcon(tab: TopLevelDestination, chosen: () -> Float, color: () -> Color) {
    val outlined = painterResource(tab.iconRes)
    val solid = painterResource(tab.chosenIconRes)
    Spacer(
        Modifier.size(ControlSize.Icon).drawBehind {
            val part = chosen()
            val tint = ColorFilter.tint(color())
            if (part < 1f) with(outlined) { draw(size, alpha = 1f - part, colorFilter = tint) }
            if (part > 0f) {
                scale(SOLID_FROM + (1f - SOLID_FROM) * part) {
                    with(solid) { draw(size, alpha = part, colorFilter = tint) }
                }
            }
        },
    )
}

/** The chosen tab's pill on its own, for the bar to move. */
@Composable
private fun ChosenPill(lit: Boolean, modifier: Modifier) = Box(modifier.chosenLight(chosen = true, lit = lit))

/**
 * Stands from the tab at [first] to the end of the tab at [last], out of [count] across the room
 * there is. Both are read while measuring, so moving it composes nothing.
 */
private fun Modifier.betweenEdges(count: Int, first: () -> Float, last: () -> Float) = layout { measurable, room ->
    val tabWidth = room.maxWidth.toFloat() / count
    val left = (first() * tabWidth).roundToInt()
    val right = ((last() + 1f) * tabWidth).roundToInt()
    val placeable = measurable.measure(Constraints.fixed((right - left).coerceAtLeast(0), room.maxHeight))
    layout(room.maxWidth, room.maxHeight) {
        // placeRelative mirrors it in right-to-left, where the row starts at the right.
        placeable.placeRelative(left, 0)
    }
}

/** The pill's two edges: no bounce, the leading one quick enough to keep up with a finger. */
private val LeadingEdge = spring<Float>(Spring.DampingRatioNoBouncy, stiffness = 600f)
private val FollowingEdge = spring<Float>(Spring.DampingRatioNoBouncy, stiffness = 280f)

/**
 * The chosen tab's brighter glass, lit from above, with a soft glow of the cover's light under it
 * when [lit]. Solid panels: plain colour.
 */
@Composable
private fun Modifier.chosenLight(chosen: Boolean, lit: Boolean): Modifier {
    if (!chosen) return this
    val colors = OpenTuneTheme.colors
    if (OpenTuneTheme.effects.solidPanels) return background(colors.hairline, CircleShape)
    val dark = colors.isDark
    val glow = if (lit) colors.light.copy(alpha = if (dark) 0.30f else 0.20f) else Color.Transparent
    return drawBehind { drawGlow(glow) }
        .background(if (dark) PillDark else PillLight, CircleShape)
        .border(1.dp, if (dark) PillRimDark else PillRimLight, CircleShape)
}

private val PillDark = fromAbove(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.07f))
private val PillLight = fromAbove(Color.White.copy(alpha = 0.92f), Color.White.copy(alpha = 0.70f))
private val PillRimDark = fromAbove(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.06f))
private val PillRimLight = fromAbove(Color.White, Color.Black.copy(alpha = 0.06f))

private fun fromAbove(top: Color, bottom: Color) = Brush.verticalGradient(listOf(top, bottom))

private fun DrawScope.drawGlow(colour: Color) {
    if (colour.alpha == 0f || size.minDimension <= 0f) return
    val centre = Offset(size.width / 2, size.height)
    val reach = size.height * 0.9f
    scale(scaleX = size.width / reach * 0.6f, scaleY = 1f, pivot = centre) {
        drawCircle(Brush.radialGradient(listOf(colour, Color.Transparent), centre, reach), reach, centre)
    }
}

/** The cover's two colours across the bar, strongest at its start, gone by two thirds. */
private fun DrawScope.drawCoverLight(colors: OpenTuneColors) {
    val strength = if (colors.isDark) LIT_DARK else LIT_LIGHT
    drawRect(
        Brush.horizontalGradient(
            0f to colors.rimA.copy(alpha = strength),
            0.55f to colors.rimB.copy(alpha = strength * 0.7f),
            0.85f to Color.Transparent,
        ),
    )
}

/** Light caught just inside the bar's top edge, brightest left of the middle and gone before the ends curve. */
private fun DrawScope.drawTopLine(strength: Float) {
    val from = size.height / 2
    val to = size.width - from
    if (to <= from) return
    val y = 1.5.dp.toPx()
    val light = Brush.horizontalGradient(
        0f to Color.Transparent,
        0.35f to Color.White.copy(alpha = strength),
        1f to Color.Transparent,
        startX = from,
        endX = to,
    )
    drawLine(light, Offset(from, y), Offset(to, y), strokeWidth = 0.75.dp.toPx())
}

/** Text that grows with the user's choice only so far, because it can't be given more room. */
@Composable
private fun LimitedTextSize(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val limited = Density(density.density, minOf(density.fontScale, LARGEST_LABELS))
    CompositionLocalProvider(LocalDensity provides limited, content = content)
}

internal val TabHeight = 56.dp
private const val LARGEST_LABELS = 1.3f
private const val LIT_DARK = 0.20f
private const val LIT_LIGHT = 0.12f
private const val TOP_LINE_DARK = 0.22f
private const val TOP_LINE_LIGHT = 0.80f

/** A tab becoming the chosen one, in milliseconds, and the size its solid icon grows from. */
private const val TAB_CHANGE = 180
private const val SOLID_FROM = 0.86f
private val TabPress = PressIndication(CircleShape, shrinks = true)

/** For the rail: tabs at full width. */
@Composable
internal fun RailTabs(selected: TopLevelDestination?, onSelect: (TopLevelDestination) -> Unit) =
    TopLevelDestination.entries.forEach { tab ->
        Tab(tab, tab == selected, { onSelect(tab) }, Modifier.fillMaxWidth().height(TabHeight))
    }
