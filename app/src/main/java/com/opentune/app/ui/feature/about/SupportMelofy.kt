package com.opentune.app.ui.feature.about

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.feature.settings.SectionTitle
import com.opentune.app.ui.mascot.Gesture
import com.opentune.app.ui.mascot.LocalMascot
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The page's one panel: two ways to give something back. Neither ever pays by itself. */
@Composable
internal fun SupportMelofy(apps: OtherApps, open: (String) -> Unit, say: (String) -> Unit) {
    val colors = OpenTuneTheme.colors
    SectionTitle(stringResource(R.string.about_support))
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = Space.Small)
            .clip(PanelShape)
            .background(if (colors.isDark) Brush.verticalGradient(listOf(colors.rimB.copy(alpha = 0.16f), colors.rimB.copy(alpha = 0.05f))) else SolidColor(colors.solid))
            .border(1.dp, Brush.verticalGradient(0f to colors.text.copy(alpha = 0.3f), 0.55f to colors.text.copy(alpha = 0.06f), 1f to Color.Transparent), PanelShape),
    ) {
        Coffee { open(MelofyLinks.COFFEE) }
        Spacer(Modifier.padding(horizontal = PanelInset).fillMaxWidth().height(1.dp).background(colors.hairline))
        Upi(apps, say)
    }
}

@Composable
private fun Coffee(onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val moves = rememberCoinMoves()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(interactionSource = null, indication = PanelPress, role = Role.Button) { moves.again(); onClick() }
            .padding(start = PanelInset, top = Space.XXLarge, end = PanelInset, bottom = PanelInset),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandCoin(Brand.COFFEE, moves, size = 60.dp)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.about_coffee), style = AboutType.PanelTitle, color = colors.text)
            Text(stringResource(R.string.about_coffee_detail), style = OpenTuneType.Artist, color = colors.textSecondary)
        }
        Icon(painterResource(R.drawable.ic_leaves), null, Modifier.size(20.dp), tint = colors.textSecondary)
    }
}

@Composable
private fun Upi(apps: OtherApps, say: (String) -> Unit) {
    val colors = OpenTuneTheme.colors
    val noApp = stringResource(R.string.about_no_upi)
    Column(Modifier.padding(PanelInset)) {
        Text(stringResource(R.string.about_upi), style = OpenTuneType.Song, color = colors.text)
        Text(MelofyLinks.UPI_ID, style = OpenTuneType.Section, color = colors.light, modifier = Modifier.padding(top = Space.XSmall))
        Text(stringResource(R.string.about_upi_detail), style = OpenTuneType.Artist, color = colors.textSecondary, modifier = Modifier.padding(top = Space.Small, bottom = Space.Large))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.Small), verticalArrangement = Arrangement.spacedBy(Space.Small)) {
            CopyButton()
            ChipButton(stringResource(R.string.about_upi_open), { if (!apps.pay()) say(noApp) })
        }
    }
}

/** It says "Copied" itself for a moment, so it is seen on every Android version and heard by TalkBack. */
@Composable
private fun CopyButton() {
    val clipboard = LocalClipboard.current
    val haptics = LocalHapticFeedback.current
    val mascot = LocalMascot.current
    val scope = rememberCoroutineScope()
    val label = stringResource(R.string.about_upi)
    val copyWords = stringResource(R.string.about_upi_copy_spoken)
    var copied by remember { mutableStateOf(false) }
    var times by remember { mutableIntStateOf(0) }
    LaunchedEffect(times) {
        if (times == 0) return@LaunchedEffect
        delay(COPIED_FOR)
        copied = false
    }
    ChipButton(
        text = stringResource(if (copied) R.string.about_copied else R.string.about_copy),
        onClick = {
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, MelofyLinks.UPI_ID)))
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                mascot?.react(Gesture.HAPPY)
                copied = true
                times++
            }
        },
        icon = if (copied) R.drawable.ic_check else R.drawable.ic_copy,
        modifier = Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            if (!copied) contentDescription = copyWords
        },
    )
}

private const val COPIED_FOR = 2_500L
private val PanelInset = 20.dp
private val PanelShape = RoundedCornerShape(Corner.Slab)
private val PanelPress = PressIndication(RoundedCornerShape(topStart = Corner.Slab, topEnd = Corner.Slab))
