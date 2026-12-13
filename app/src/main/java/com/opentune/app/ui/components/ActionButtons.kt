package com.opentune.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType

/** The one thing a screen most wants pressed, in the action colour. */
@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    Box(
        modifier = modifier
            .heightIn(min = ActionHeight)
            .clip(ActionShape)
            .background(colors.action)
            .clickable(interactionSource = null, indication = ActionPress, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = OpenTuneType.Action, color = colors.onAction)
    }
}

/** A quieter button with words, and an icon before them if [icon] is given. */
@Composable
fun ChipButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = modifier
            .heightIn(min = ChipHeight)
            .clip(ChipShape)
            .background(colors.text.copy(alpha = CHIP_FILL))
            .border(1.dp, colors.hairline, ChipShape)
            .clickable(interactionSource = null, indication = ChipPress, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(painterResource(it), null, Modifier.size(20.dp)) }
        Text(text, style = OpenTuneType.Chip, color = colors.text)
    }
}

private val ActionHeight = 52.dp
private val ChipHeight = 48.dp
private val ActionShape = RoundedCornerShape(26.dp)
private val ChipShape = RoundedCornerShape(24.dp)
private val ActionPress = PressIndication(ActionShape, shrinks = true)
private val ChipPress = PressIndication(ChipShape, shrinks = true)
private const val CHIP_FILL = 0.07f

@Preview
@Composable
private fun ButtonsPreview() = OpenTuneTheme {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MainButton("Try again", {})
        ChipButton("Try again", {}, icon = R.drawable.ic_history)
    }
}
