package com.opentune.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import com.opentune.app.ui.theme.ControlSize

/** An icon to press, named [label] to TalkBack. It is dimmed when it can't be used. */
@Composable
fun RoundButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = ControlSize.Touch,
    iconSize: Dp = ControlSize.Icon,
    tint: Color = LocalContentColor.current,
    behindIcon: @Composable () -> Unit = {},
) {
    Box(
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = null,
                indication = RoundPress,
                enabled = enabled,
                onClickLabel = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        behindIcon()
        Icon(painterResource(icon), label, Modifier.size(iconSize).alpha(if (enabled) 1f else DIMMED), tint = tint)
    }
}

private val RoundPress = PressIndication(CircleShape, shrinks = true)
private const val DIMMED = 0.38f
