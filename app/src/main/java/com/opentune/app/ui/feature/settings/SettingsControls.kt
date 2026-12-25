package com.opentune.app.ui.feature.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.mascot.Gesture
import com.opentune.app.ui.mascot.LocalMascot
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** A switch with its name and what it does; the whole row is the switch. The hand feels it, and the mascot sees it. */
@Composable
internal fun SettingSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit, divided: Boolean = true) {
    val haptics = LocalHapticFeedback.current
    val mascot = LocalMascot.current
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    Row(
        modifier = Modifier
            .settingRow(divided)
            .toggleable(checked, interactionSource = touches, indication = RowPress, role = Role.Switch) { on ->
                haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                mascot?.react(if (on) Gesture.NOD else Gesture.SHAKE)
                onChange(on)
            },
        horizontalArrangement = Arrangement.spacedBy(Space.Large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowWords(title, detail, Modifier.weight(1f))
        SwitchMark(checked, pressed)
    }
}

/** The switch itself: its knob slides, and is pressed wide under the finger. */
@Composable
private fun SwitchMark(on: Boolean, pressed: Boolean) {
    val colors = OpenTuneTheme.colors
    val slid by animateFloatAsState(if (on) 1f else 0f, slide(), label = "switch")
    val wide by animateFloatAsState(if (pressed) 1f else 0f, slide(), label = "knob")
    Spacer(
        Modifier.size(SwitchWidth, SwitchHeight).drawBehind {
            val part = if (layoutDirection == LayoutDirection.Rtl) 1f - slid else slid
            val lit = slid.coerceIn(0f, 1f)
            val round = CornerRadius(size.height / 2)
            drawRoundRect(lerp(colors.hairline, colors.light, lit), cornerRadius = round)
            val edge = 1.5.dp.toPx()
            drawRoundRect(
                colors.textSecondary.copy(alpha = colors.textSecondary.alpha * (1f - lit)),
                Offset(edge / 2, edge / 2),
                Size(size.width - edge, size.height - edge),
                CornerRadius((size.height - edge) / 2),
                Stroke(edge),
            )
            val knob = (KnobOff.toPx() + (KnobOn - KnobOff).toPx() * lit)
            val length = knob + KnobStretch.toPx() * wide
            val gap = (size.height - knob) / 2
            drawRoundRect(
                lerp(colors.textSecondary, if (colors.isDark) colors.fieldDeep else colors.solid, lit),
                Offset(gap + (size.width - gap * 2 - length) * part, gap),
                Size(length, knob),
                CornerRadius(knob / 2),
            )
        },
    )
}

/** System, Dark or Light. */
@Composable
internal fun ThemeChoices(chosen: ThemeChoice, onChoose: (ThemeChoice) -> Unit, modifier: Modifier = Modifier) =
    SettingChoice(ThemeChoice.entries, chosen, { stringResource(it.label) }, onChoose, modifier)

/** Two or three choices in one track; what marks the chosen one slides to it. */
@Composable
internal fun <T> SettingChoice(
    choices: List<T>,
    chosen: T,
    label: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OpenTuneTheme.colors
    val haptics = LocalHapticFeedback.current
    val mascot = LocalMascot.current
    val at by animateFloatAsState(choices.indexOf(chosen).toFloat(), slide(), label = "choice")
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .border(1.dp, colors.hairline, TrackShape)
            .padding(TrackInset)
            .drawBehind {
                val wide = size.width / choices.size
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - wide * (at + 1) else wide * at
                drawRoundRect(colors.action, Offset(left, 0f), Size(wide, size.height), CornerRadius(ChoiceCorner.toPx()))
            }
            .selectableGroup(),
    ) {
        choices.forEach { choice ->
            val selected = choice == chosen
            val words by animateColorAsState(if (selected) colors.onAction else colors.text, slide(), label = "words")
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = ControlSize.Touch)
                    .clip(ChoiceShape)
                    .selectable(selected, interactionSource = null, indication = ChoicePress, role = Role.RadioButton) {
                        if (!selected) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            mascot?.react(Gesture.NOD)
                        }
                        onChoose(choice)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(choice), style = OpenTuneType.Chip, color = words, modifier = Modifier.padding(Space.Small))
            }
        }
    }
}

internal val ThemeChoice.label: Int
    get() = when (this) {
        ThemeChoice.SYSTEM -> R.string.settings_theme_system
        ThemeChoice.DARK -> R.string.settings_theme_dark
        ThemeChoice.LIGHT -> R.string.settings_theme_light
    }

/** Quick and without a bounce: what a finger set in motion, but didn't throw. */
@Composable
private fun <T> slide(): FiniteAnimationSpec<T> = if (OpenTuneTheme.effects.lessMotion) snap() else spring(dampingRatio = 1f, stiffness = 520f)

private val SwitchWidth = 54.dp
private val SwitchHeight = 32.dp
private val KnobOff = 20.dp
private val KnobOn = 26.dp
private val KnobStretch = 5.dp
private val TrackInset = 4.dp
private val ChoiceCorner = 24.dp
private val TrackShape = RoundedCornerShape(28.dp)
private val ChoiceShape = RoundedCornerShape(ChoiceCorner)
private val ChoicePress = PressIndication(ChoiceShape, shrinks = true)
