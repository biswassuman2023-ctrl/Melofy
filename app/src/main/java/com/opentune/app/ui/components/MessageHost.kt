package com.opentune.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space
import kotlinx.coroutines.delay

/**
 * Short messages, one at a time. Material's [SnackbarHostState] keeps them in order; how they look
 * is Melofy's. They stay longer for people who have told Android that they need more time.
 */
@Composable
fun MessageHost(messages: SnackbarHostState, modifier: Modifier = Modifier) {
    val message = messages.currentSnackbarData
    val effects = OpenTuneTheme.effects
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(message) {
        val shown = message?.visuals ?: return@LaunchedEffect
        val wanted = shown.duration.millis ?: return@LaunchedEffect
        delay(accessibility?.calculateRecommendedTimeoutMillis(wanted, containsControls = shown.actionLabel != null) ?: wanted)
        message.dismiss()
    }
    AnimatedContent(
        targetState = message,
        modifier = modifier,
        transitionSpec = {
            fadeIn(Motion.fade(Motion.LESS_MOTION_FADE, effects)) togetherWith
                fadeOut(Motion.fade(Motion.LESS_MOTION_FADE, effects)) using null
        },
        contentAlignment = Alignment.BottomCenter,
        label = "message",
    ) { shown -> if (shown != null) Message(shown) }
}

private val SnackbarDuration.millis: Long?
    get() = when (this) {
        SnackbarDuration.Short -> 4_000
        SnackbarDuration.Long -> 10_000
        SnackbarDuration.Indefinite -> null
    }

@Composable
private fun Message(message: SnackbarData) {
    val colors = OpenTuneTheme.colors
    val action = message.visuals.actionLabel
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .dropShadow(MessageShape, Shadow(radius = 28.dp, color = colors.shade, offset = DpOffset(0.dp, 12.dp)))
            .background(colors.action, MessageShape)
            .heightIn(min = MessageHeight)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                dismiss {
                    message.dismiss()
                    true
                }
            }
            .padding(start = Space.XLarge, end = if (action == null) Space.XLarge else Space.XSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongText(
            text = message.visuals.message,
            style = OpenTuneType.Message,
            modifier = Modifier.weight(1f).padding(vertical = Space.Small),
            color = colors.onAction,
            maxLines = 3,
        )
        if (action != null) {
            CompositionLocalProvider(LocalContentColor provides colors.onAction) {
                ActionButton(action, message::performAction)
            }
        }
    }
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) = Box(
    modifier = Modifier
        .heightIn(min = ControlSize.Touch)
        .clickable(interactionSource = null, indication = MessagePress, role = Role.Button, onClick = onClick)
        .padding(horizontal = Space.Large),
    contentAlignment = Alignment.Center,
) { Text(label, style = OpenTuneType.Song) }

private val MessageHeight = 56.dp
private val MessageShape = RoundedCornerShape(28.dp)
private val MessagePress = PressIndication(RoundedCornerShape(24.dp), shrinks = true)

@Preview
@Composable
private fun MessagePreview() = OpenTuneTheme {
    Message(object : SnackbarData {
        override val visuals = object : SnackbarVisuals {
            override val message = "Removed Night Bus Home."
            override val actionLabel = "Undo"
            override val withDismissAction = false
            override val duration = SnackbarDuration.Long
        }

        override fun performAction() = Unit
        override fun dismiss() = Unit
    })
}
