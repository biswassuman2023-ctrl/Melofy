package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** System, Dark or Light. */
@Composable
internal fun ThemeChoices(chosen: ThemeChoice, onChoose: (ThemeChoice) -> Unit, modifier: Modifier = Modifier) =
    ChoiceTrack(ThemeChoice.entries, chosen, { stringResource(it.label) }, onChoose, modifier)

/** Two or three choices in one track, the chosen one solid. */
@Composable
internal fun <T> ChoiceTrack(
    choices: List<T>,
    chosen: T,
    label: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .border(1.dp, colors.hairline, TrackShape)
            .padding(TrackInset)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(TrackInset),
    ) {
        choices.forEach { choice ->
            val selected = choice == chosen
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = ControlSize.Touch)
                    .clip(ChoiceShape)
                    .background(if (selected) colors.action else Color.Transparent)
                    .selectable(selected, interactionSource = null, indication = ChoicePress, role = Role.RadioButton) { onChoose(choice) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(choice),
                    style = OpenTuneType.Chip,
                    color = if (selected) colors.onAction else colors.text,
                    modifier = Modifier.padding(horizontal = Space.Small, vertical = Space.Small),
                )
            }
        }
    }
}

private val ThemeChoice.label: Int
    get() = when (this) {
        ThemeChoice.SYSTEM -> R.string.settings_theme_system
        ThemeChoice.DARK -> R.string.settings_theme_dark
        ThemeChoice.LIGHT -> R.string.settings_theme_light
    }

/** A switch with its name and what it does; the whole row is the switch. */
@Composable
internal fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit, divided: Boolean = true) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier
            .settingRow(divided)
            .toggleable(checked, interactionSource = null, indication = RowPress, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowWords(title, detail, Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.field,
                checkedTrackColor = colors.text,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.hairline,
                uncheckedBorderColor = colors.textSecondary,
            ),
        )
    }
}

/** A row that leads somewhere or does something once pressed. */
@Composable
internal fun LinkRow(title: String, detail: String?, onClick: () -> Unit, divided: Boolean = true, chevron: Boolean = false) {
    Row(
        modifier = Modifier
            .settingRow(divided)
            .clickable(interactionSource = null, indication = RowPress, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowWords(title, detail, Modifier.weight(1f))
        if (chevron) Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(ControlSize.Icon), tint = OpenTuneTheme.colors.textSecondary)
    }
}

/** Something to read, with nothing to press. */
@Composable
internal fun InfoRow(title: String, value: String?, divided: Boolean = true) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier.settingRow(divided),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = if (value == null) OpenTuneType.Artist else OpenTuneType.Song, color = if (value == null) colors.textSecondary else colors.text, modifier = Modifier.weight(1f))
        value?.let { Text(it, style = OpenTuneType.Artist, color = colors.textSecondary) }
    }
}

@Composable
private fun RowWords(title: String, detail: String?, modifier: Modifier) {
    Column(modifier) {
        Text(title, style = OpenTuneType.Song, color = OpenTuneTheme.colors.text)
        detail?.let { Text(it, style = OpenTuneType.Artist, color = OpenTuneTheme.colors.textSecondary) }
    }
}

/** At least 60 high, with a hairline above unless it is the first in its group. */
@Composable
private fun Modifier.settingRow(divided: Boolean): Modifier {
    val line = OpenTuneTheme.colors.hairline
    return fillMaxWidth()
        .heightIn(min = RowHeight)
        .drawBehind { if (divided) drawLine(line, Offset.Zero, Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) }
        .padding(vertical = Space.Small)
}

private val RowHeight = 60.dp
private val TrackInset = 4.dp
private val TrackShape = RoundedCornerShape(28.dp)
private val ChoiceShape = RoundedCornerShape(24.dp)
private val ChoicePress = PressIndication(ChoiceShape, shrinks = true)
private val RowPress = PressIndication(RoundedCornerShape(12.dp), shrinks = false)
