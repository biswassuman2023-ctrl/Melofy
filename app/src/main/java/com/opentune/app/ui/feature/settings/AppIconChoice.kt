package com.opentune.app.ui.feature.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.AppIcon
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.mascot.Gesture
import com.opentune.app.ui.mascot.LocalMascot
import com.opentune.app.ui.mascot.LocalNight
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** The icon on the home screen: the star on each of its grounds, drawn from the very pictures the launcher gets. */
@Composable
internal fun AppIconChoice(chosen: AppIcon, onChoose: (AppIcon) -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    Column(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.settings_icon), style = OpenTuneType.Section, color = colors.text, modifier = Modifier.semantics { heading() })
        Text(
            stringResource(R.string.settings_icon_detail),
            style = OpenTuneType.Artist,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = Space.XSmall, bottom = Space.Large),
        )
        Column(Modifier.widthIn(max = GridWidth).selectableGroup(), verticalArrangement = Arrangement.spacedBy(Space.Medium)) {
            AppIcon.entries.chunked(IN_A_ROW).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Space.Small)) {
                    row.forEach { IconTile(it, it == chosen, { onChoose(it) }, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun IconTile(icon: AppIcon, selected: Boolean, onChoose: () -> Unit, modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    val haptics = LocalHapticFeedback.current
    val mascot = LocalMascot.current
    val on by animateFloatAsState(if (selected) 1f else 0f, Motion.fade(Motion.FIELD_ICON, OpenTuneTheme.effects), label = "icon")
    Column(
        modifier
            .selectable(selected, interactionSource = null, indication = TilePress, role = Role.RadioButton) {
                if (!selected) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    mascot?.react(Gesture.NOD)
                }
                onChoose()
            }
            .padding(Space.XSmall),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.Small),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            Spacer(Modifier.fillMaxSize().graphicsLayer { alpha = on }.border(2.dp, colors.light, RingShape))
            Box(Modifier.fillMaxSize().padding(RingGap).clip(IconShape).border(1.dp, colors.hairline, IconShape)) {
                IconLayers(icon)
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .graphicsLayer { alpha = on; scaleX = 0.6f + 0.4f * on; scaleY = 0.6f + 0.4f * on }
                    .size(MarkSize)
                    .background(colors.action, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(MarkSize * 0.7f), tint = colors.onAction) }
        }
        Text(
            stringResource(icon.label),
            style = OpenTuneType.Label,
            color = if (selected) colors.text else colors.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

/** The app's icon as a launcher shows it, by itself. */
@Composable
internal fun AppIconPicture(icon: AppIcon, modifier: Modifier = Modifier) =
    Box(modifier.clip(IconShape).border(1.dp, Color.White.copy(alpha = 0.18f), IconShape)) { IconLayers(icon) }

/** Melofy's star on a ground of the mascot's own light, whichever that is now. */
@Composable
internal fun AppIconInMascotLight(modifier: Modifier = Modifier) {
    val night = LocalNight.current
    Box(modifier.clip(IconShape).background(Brush.linearGradient(listOf(night.pool, night.blue, night.violet))).border(1.dp, Color.White.copy(alpha = 0.18f), IconShape)) {
        Image(painterResource(R.drawable.app_icon_star), null, Modifier.fillMaxSize().graphicsLayer { scaleX = SHOWN; scaleY = SHOWN })
    }
}

/** A launcher shows the middle 72 of an icon's 108. */
@Composable
private fun IconLayers(icon: AppIcon) = listOf(icon.ground, icon.star).forEach {
    Image(painterResource(it), null, Modifier.fillMaxSize().graphicsLayer { scaleX = SHOWN; scaleY = SHOWN })
}

private val AppIcon.label: Int
    @StringRes get() = when (this) {
        AppIcon.NIGHT -> R.string.icon_night
        AppIcon.PRISM -> R.string.icon_prism
        AppIcon.DUSK -> R.string.icon_dusk
        AppIcon.TIDE -> R.string.icon_tide
        AppIcon.ROSE -> R.string.icon_rose
        AppIcon.EMBER -> R.string.icon_ember
        AppIcon.HONEY -> R.string.icon_honey
        AppIcon.PAPER -> R.string.icon_paper
    }

private val AppIcon.ground: Int
    @DrawableRes get() = when (this) {
        AppIcon.NIGHT -> R.drawable.app_icon_night_ground
        AppIcon.PRISM -> R.drawable.app_icon_prism_ground
        AppIcon.DUSK -> R.drawable.app_icon_dusk_ground
        AppIcon.TIDE -> R.drawable.app_icon_tide_ground
        AppIcon.ROSE -> R.drawable.app_icon_rose_ground
        AppIcon.EMBER -> R.drawable.app_icon_ember_ground
        AppIcon.HONEY -> R.drawable.app_icon_honey_ground
        AppIcon.PAPER -> R.drawable.app_icon_paper_ground
    }

private val AppIcon.star: Int
    @DrawableRes get() = when (this) {
        AppIcon.PRISM -> R.drawable.app_icon_star_prism
        AppIcon.HONEY, AppIcon.PAPER -> R.drawable.app_icon_star_dark
        else -> R.drawable.app_icon_star
    }

private const val IN_A_ROW = 4
private const val SHOWN = 108f / 72f
private val GridWidth = 420.dp
private val RingGap = 5.dp
private val MarkSize = 22.dp
private val IconShape = RoundedCornerShape(26)
private val RingShape = RoundedCornerShape(28)
private val TilePress = PressIndication(RoundedCornerShape(20.dp), shrinks = true)
