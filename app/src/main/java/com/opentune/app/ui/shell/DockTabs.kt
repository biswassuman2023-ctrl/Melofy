package com.opentune.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType

/**
 * The tabs side by side, inside the tab bar's capsule. [lit]: a song is playing, and the bar takes
 * its cover's two colours as a faint light from the start edge.
 */
@Composable
fun DockTabs(selected: TopLevelDestination?, onSelect: (TopLevelDestination) -> Unit, lit: Boolean, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val solid = OpenTuneTheme.effects.solidPanels
    Row(
        modifier
            .fillMaxSize()
            .drawBehind { if (lit && !solid) drawCoverLight(colors) }
            .selectableGroup(),
    ) {
        TopLevelDestination.entries.forEach { tab ->
            Tab(tab, tab == selected, { onSelect(tab) }, Modifier.weight(1f).fillMaxSize(), lit)
        }
    }
}

@Composable
internal fun Tab(tab: TopLevelDestination, selected: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier, lit: Boolean = false) {
    val color = if (selected) OpenTuneTheme.colors.text else OpenTuneTheme.colors.textSecondary
    Column(
        modifier = modifier
            .chosenLight(selected, lit)
            .selectable(selected = selected, interactionSource = null, indication = TabPress, role = Role.Tab, onClick = onSelect),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(if (selected) tab.chosenIconRes else tab.iconRes), contentDescription = null, tint = color)
        Spacer(Modifier.height(2.dp))
        LimitedTextSize {
            Text(
                text = stringResource(tab.labelRes),
                color = color,
                style = if (selected) OpenTuneType.LabelChosen else OpenTuneType.Label,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
            )
        }
    }
}

/**
 * Search: not a tab, but a round button of its own. While Search is on screen it is lit like the
 * chosen tab, and says so.
 */
@Composable
internal fun SearchButton(searching: Boolean, lit: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.destination_search)
    Box(
        modifier
            .fillMaxSize()
            .chosenLight(searching, lit)
            .clickable(interactionSource = null, indication = TabPress, role = Role.Button, onClickLabel = null, onClick = onClick)
            .semantics { selected = searching },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_search),
            contentDescription = label,
            modifier = Modifier.size(SearchIcon),
            tint = OpenTuneTheme.colors.text,
        )
    }
}

/** The chosen tab's brighter glass, with a soft glow of the cover's light under it when [lit]. */
@Composable
private fun Modifier.chosenLight(chosen: Boolean, lit: Boolean): Modifier {
    if (!chosen) return this
    val colors = OpenTuneTheme.colors
    val solid = OpenTuneTheme.effects.solidPanels
    val fill = when {
        solid -> colors.hairline
        colors.isDark -> Color.White.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.78f)
    }
    val rim = if (colors.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.05f)
    val glow = if (lit && !solid) colors.light.copy(alpha = if (colors.isDark) 0.34f else 0.22f) else Color.Transparent
    return drawBehind { drawGlow(glow) }
        .background(fill, CircleShape)
        .then(if (solid) Modifier else Modifier.border(1.dp, rim, CircleShape))
}

private fun DrawScope.drawGlow(colour: Color) {
    if (colour.alpha == 0f) return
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

/** Text that grows with the user's choice only so far, because it can't be given more room. */
@Composable
private fun LimitedTextSize(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val limited = Density(density.density, minOf(density.fontScale, LARGEST_LABELS))
    CompositionLocalProvider(LocalDensity provides limited, content = content)
}

internal val TabHeight = 56.dp
private val SearchIcon = 26.dp
private const val LARGEST_LABELS = 1.3f
private const val LIT_DARK = 0.20f
private const val LIT_LIGHT = 0.12f
private val TabPress = PressIndication(CircleShape)

/** For the rail: tabs at full width. */
@Composable
internal fun RailTabs(selected: TopLevelDestination?, onSelect: (TopLevelDestination) -> Unit) =
    TopLevelDestination.entries.forEach { tab ->
        Tab(tab, tab == selected, { onSelect(tab) }, Modifier.fillMaxWidth().height(TabHeight))
    }
