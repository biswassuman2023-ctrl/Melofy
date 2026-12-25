package com.opentune.app.ui.feature.settings

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.SettingsColour
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.mascot.Gesture
import com.opentune.app.ui.mascot.LocalMascot
import com.opentune.app.ui.mascot.LocalPlayingCover
import com.opentune.app.ui.mascot.MascotTint
import com.opentune.app.ui.mascot.Night
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** The light Settings and the mascot stand in. The page itself changes as one is pressed. */
@Composable
internal fun SettingsColourChoice(chosen: SettingsColour, onChoose: (SettingsColour) -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    Column(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.settings_colour), style = OpenTuneType.Section, color = colors.text, modifier = Modifier.semantics { heading() })
        Text(
            stringResource(R.string.settings_colour_detail),
            style = OpenTuneType.Artist,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = Space.XSmall, bottom = Space.Medium),
        )
        Column(Modifier.widthIn(max = GridWidth).selectableGroup(), verticalArrangement = Arrangement.spacedBy(Space.Small)) {
            SettingsColour.entries.chunked(IN_A_ROW).forEach { row ->
                Row {
                    row.forEach { Swatch(it, it == chosen, { onChoose(it) }, Modifier.weight(1f)) }
                    repeat(IN_A_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Swatch(colour: SettingsColour, selected: Boolean, onChoose: () -> Unit, modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    val haptics = LocalHapticFeedback.current
    val mascot = LocalMascot.current
    val cover = LocalPlayingCover.current
    val on by animateFloatAsState(if (selected) 1f else 0f, Motion.fade(Motion.FIELD_ICON, OpenTuneTheme.effects), label = "colour")
    val gradient = remember(colour, cover) {
        val tint = MascotTint.of(colour, cover)
        // The mascot's own colours from its flame to its feet.
        Brush.linearGradient(listOf(Color(0xFF35D6FF), Night.Own.blue, Night.Own.violet).map { tint?.turned(it, brighter = true) ?: it })
    }
    Column(
        modifier
            .selectable(selected, interactionSource = null, indication = SwatchPress, role = Role.RadioButton) {
                if (!selected) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    mascot?.react(Gesture.HAPPY)
                }
                onChoose()
            }
            .padding(vertical = Space.Small),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.XSmall),
    ) {
        Box(Modifier.size(SwatchSize), contentAlignment = Alignment.Center) {
            Spacer(Modifier.fillMaxSize().graphicsLayer { alpha = on }.border(2.dp, colors.light, CircleShape))
            Box(Modifier.fillMaxSize().padding(5.dp).background(gradient, CircleShape), contentAlignment = Alignment.Center) {
                if (colour == SettingsColour.COVER) Icon(painterResource(R.drawable.ic_cover_missing), null, Modifier.size(20.dp), tint = Color.White)
            }
        }
        Text(stringResource(colour.label), style = OpenTuneType.Label, color = if (selected) colors.text else colors.textSecondary, maxLines = 1)
    }
}

private val SettingsColour.label: Int
    @StringRes get() = when (this) {
        SettingsColour.BLUE -> R.string.colour_blue
        SettingsColour.CYAN -> R.string.colour_cyan
        SettingsColour.GREEN -> R.string.colour_green
        SettingsColour.YELLOW -> R.string.colour_yellow
        SettingsColour.ORANGE -> R.string.colour_orange
        SettingsColour.RED -> R.string.colour_red
        SettingsColour.PINK -> R.string.colour_pink
        SettingsColour.PURPLE -> R.string.colour_purple
        SettingsColour.COVER -> R.string.colour_cover
    }

private const val IN_A_ROW = 5
private val GridWidth = 420.dp
private val SwatchSize = 52.dp
private val SwatchPress = PressIndication(RoundedCornerShape(20.dp), shrinks = true)
