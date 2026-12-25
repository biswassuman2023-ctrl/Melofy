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
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The five tabs side by side, inside the bar's capsule. The chosen tab lies in a pill of brighter
 * glass, one piece that glides to the tab chosen: the edge that leads is a little quicker than the
 * one that follows, so it stretches on the way and settles without a bounce (at once with less motion).
 */
@Composable
fun DockTabs(selected: TopLevelDestination?, onSelect: (TopLevelDestination) -> Unit, modifier: Modifier = Modifier) {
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
    Box(modifier.fillMaxSize().padding(BarInset)) {
        if (index >= 0) {
            Box(Modifier.betweenEdges(tabs.size, { min(start.value, end.value) }, { max(start.value, end.value) }).chosenGlass(true))
        }
        Row(Modifier.fillMaxSize().selectableGroup()) {
            tabs.forEach { tab ->
                Tab(tab, tab == selected, { onSelect(tab) }, Modifier.weight(1f).fillMaxSize(), drawsPill = false)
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
    drawsPill: Boolean = true,
) {
    val colors = OpenTuneTheme.colors
    val lessMotion = OpenTuneTheme.effects.lessMotion
    val haptics = LocalHapticFeedback.current
    val quiet = colors.text.copy(alpha = quietTab(colors.isDark))
    val strong = colors.text
    // How far the tab is on its way to being chosen; read only while drawing.
    val chosen = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (lessMotion) snap() else tween(TAB_CHANGE, easing = FastOutSlowInEasing),
        label = "tab",
    )
    Column(
        modifier = modifier
            .then(if (drawsPill) Modifier.chosenGlass(selected) else Modifier)
            .selectable(selected = selected, interactionSource = null, indication = TabPress, role = Role.Tab) {
                if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onSelect()
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val icon = painterResource(tab.iconRes)
        Spacer(
            Modifier.size(IconSize).drawBehind {
                scale(if (lessMotion) 1f else RESTING_SCALE + (1f - RESTING_SCALE) * chosen.value) {
                    with(icon) { draw(size, colorFilter = ColorFilter.tint(lerp(quiet, strong, chosen.value))) }
                }
            },
        )
        Spacer(Modifier.height(LabelGap))
        LimitedTextSize {
            BasicText(
                text = stringResource(tab.labelRes),
                style = OpenTuneType.Tab,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                color = { lerp(quiet, strong, chosen.value) },
            )
        }
    }
}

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
private val LeadingEdge = spring<Float>(Spring.DampingRatioNoBouncy, stiffness = 480f)
private val FollowingEdge = spring<Float>(Spring.DampingRatioNoBouncy, stiffness = 260f)

/** The chosen tab's brighter glass, with a hair of light on its upper edge. Solid panels: plain colour. */
@Composable
private fun Modifier.chosenGlass(chosen: Boolean): Modifier {
    if (!chosen) return this
    val colors = OpenTuneTheme.colors
    if (OpenTuneTheme.effects.solidPanels) return background(colors.hairline, CircleShape)
    return background(if (colors.isDark) PillDark else PillLight, CircleShape)
        .border(0.75.dp, if (colors.isDark) PillRimDark else PillRimLight, CircleShape)
}

private val PillDark = fromAbove(Color.White.copy(alpha = 0.17f), Color.White.copy(alpha = 0.12f))
private val PillLight = fromAbove(Color.Black.copy(alpha = 0.055f), Color.Black.copy(alpha = 0.085f))
private val PillRimDark = fromAbove(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.03f))
private val PillRimLight = fromAbove(Color.Black.copy(alpha = 0.03f), Color.Black.copy(alpha = 0.06f))

private fun fromAbove(top: Color, bottom: Color) = Brush.verticalGradient(listOf(top, bottom))

/** Text that grows with the user's choice only so far, because it can't be given more room. */
@Composable
private fun LimitedTextSize(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val limited = Density(density.density, minOf(density.fontScale, LARGEST_LABELS))
    CompositionLocalProvider(LocalDensity provides limited, content = content)
}

internal val TabHeight = 56.dp
private const val LARGEST_LABELS = 1.15f

/** How strong an icon and label that aren't chosen are. On pale glass less would be hard to read. */
internal fun quietTab(isDark: Boolean) = if (isDark) 0.62f else 0.80f

/** A tab becoming the chosen one, in milliseconds, and the size its icon grows from. */
private const val TAB_CHANGE = 260
private const val RESTING_SCALE = 0.92f
private val IconSize = 23.dp
private val LabelGap = 3.dp
private val TabPress = PressIndication(CircleShape, shrinks = true)

/** For the rail: tabs at full width, a little lower where the window is. */
@Composable
internal fun ColumnScope.RailTabs(selected: TopLevelDestination?, onSelect: (TopLevelDestination) -> Unit) =
    TopLevelDestination.entries.forEach { tab ->
        Tab(tab, tab == selected, { onSelect(tab) }, Modifier.weight(1f, fill = false).fillMaxWidth().height(TabHeight))
    }
