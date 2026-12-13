package com.opentune.app.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** The tabs side by side, along the bottom of the dock. */
@Composable
fun DockTabs(selected: TopLevelDestination?, onSelect: (TopLevelDestination) -> Unit, modifier: Modifier = Modifier) =
    Row(modifier.fillMaxWidth().padding(horizontal = Space.Small).selectableGroup()) {
        TopLevelDestination.entries.forEach { tab ->
            Tab(tab, tab == selected, { onSelect(tab) }, Modifier.weight(1f).height(TabHeight))
        }
    }

@Composable
internal fun Tab(tab: TopLevelDestination, selected: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier) {
    val color = if (selected) OpenTuneTheme.colors.text else OpenTuneTheme.colors.textSecondary
    Column(
        modifier = modifier.selectable(
            selected = selected,
            interactionSource = null,
            indication = TabPress,
            role = Role.Tab,
            onClick = onSelect,
        ),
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

/** Text that grows with the user's choice only so far, because it can't be given more room. */
@Composable
private fun LimitedTextSize(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val limited = Density(density.density, minOf(density.fontScale, LARGEST_LABELS))
    CompositionLocalProvider(LocalDensity provides limited, content = content)
}

internal val TabHeight = 56.dp
private const val LARGEST_LABELS = 1.3f
private val TabPress = PressIndication(RoundedCornerShape(28.dp))
