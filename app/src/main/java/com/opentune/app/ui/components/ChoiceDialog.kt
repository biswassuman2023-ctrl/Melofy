package com.opentune.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** One of the things to choose from, and what choosing it does. */
@Immutable
class Choice(val label: String, val detail: String? = null, val chosen: Boolean = false, val onChoose: () -> Unit)

/** One choice out of a few; choosing closes it. [extra] is one more action, such as turning it off. Solid, like every dialog. */
@Composable
fun ChoiceDialog(title: String, choices: List<Choice>, onDismiss: () -> Unit, extra: Choice? = null) {
    val colors = OpenTuneTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.dialog_close), style = OpenTuneType.Song, color = colors.text) } },
        dismissButton = extra?.let {
            {
                TextButton(onClick = {
                    onDismiss()
                    it.onChoose()
                }) { Text(it.label, style = OpenTuneType.Song, color = colors.textSecondary) }
            }
        },
        title = { Text(title, style = OpenTuneType.Section, color = colors.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                choices.forEach { choice ->
                    ChoiceRow(choice) {
                        onDismiss()
                        choice.onChoose()
                    }
                }
            }
        },
        shape = RoundedCornerShape(Corner.Dock),
        containerColor = colors.solid,
    )
}

@Composable
private fun ChoiceRow(choice: Choice, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RowHeight)
            .clip(RowShape)
            .selectable(choice.chosen, interactionSource = null, indication = RowPress, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(choice.label, style = OpenTuneType.Song, color = colors.text)
            choice.detail?.let { Text(it, style = OpenTuneType.Artist, color = colors.textSecondary) }
        }
        if (choice.chosen) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(ControlSize.Icon), tint = colors.text)
    }
}

private val RowHeight = 52.dp
private val RowShape = RoundedCornerShape(14.dp)
private val RowPress = PressIndication(RowShape)
