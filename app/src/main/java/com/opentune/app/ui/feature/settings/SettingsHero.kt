package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.mascot.Gesture
import com.opentune.app.ui.mascot.LocalNight
import com.opentune.app.ui.mascot.Mascot
import com.opentune.app.ui.mascot.MascotState
import com.opentune.app.ui.mascot.NightColours
import com.opentune.app.ui.mascot.nightScene
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/**
 * The top of Settings: night, and the mascot standing in its own light beside the page's name. At the
 * side of a [turned] window the name stands above it.
 */
@Composable
internal fun SettingsHero(mascot: MascotState, inset: PaddingValues, onBack: (() -> Unit)?, turned: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.clip(if (turned) SideNightShape else NightShape).nightScene(mascot = Offset(0.66f, 0.56f), LocalNight.current)) {
        Box(Modifier.matchParentSize().padding(inset)) {
            Mascot(
                mascot,
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(top = if (turned) BelowTheTitle else Space.XLarge, end = if (turned) Space.Huge else Space.Medium, bottom = FeetAbove)
                    .petting(mascot),
                onGround = true,
            )
            Text(
                stringResource(R.string.settings_title),
                style = OpenTuneType.Hero,
                color = NightColours.Words,
                maxLines = 1,
                modifier = if (turned) {
                    Modifier.padding(start = if (onBack != null) BesideBack else Space.Large, top = Space.Medium)
                } else {
                    Modifier.align(Alignment.BottomStart).padding(start = Space.ScreenEdge, end = Space.ScreenEdge, bottom = Space.XLarge)
                }.semantics { heading() },
            )
        }
        BackButton(onBack, Modifier.padding(inset))
    }
}

/**
 * The top of one part: its name under the way back, or beside it in a low window, and the mascot
 * looking over the edge. With [below], the night goes on under that edge and holds it.
 */
@Composable
internal fun PageBand(title: String, onBack: (() -> Unit)?, mascot: MascotState, inset: PaddingValues, modifier: Modifier = Modifier, below: (@Composable () -> Unit)? = null) {
    if (below == null) {
        Box(modifier.fillMaxWidth().clip(BandShape).nightScene(mascot = Offset(0.8f, 0.9f), LocalNight.current)) { Peeking(title, onBack, mascot, inset) }
    } else {
        Column(modifier.fillMaxWidth().clip(BandShape).nightScene(mascot = Offset(0.8f, 0.36f), LocalNight.current)) {
            Box(Modifier.fillMaxWidth().clipToBounds()) { Peeking(title, onBack, mascot, inset) }
            Box(Modifier.padding(inset.sides())) { below() }
        }
    }
}

@Composable
private fun BoxScope.Peeking(title: String, onBack: (() -> Unit)?, mascot: MascotState, inset: PaddingValues) {
    val low = LocalWindowInfo.current.containerSize.let { it.width > it.height }
    val peek = if (low) LowPeekHeight else PeekHeight
    Mascot(
        mascot,
        Modifier
            .align(Alignment.BottomEnd)
            .padding(inset)
            .padding(end = Space.Large)
            .offset(y = peek * BELOW_THE_EDGE)
            .height(peek)
            .petting(mascot),
    )
    if (low) {
        Row(Modifier.padding(inset).heightIn(min = LowBandHeight).padding(end = PeekRoom, bottom = Space.Small), verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            BandTitle(title, Modifier.padding(start = Space.Small, top = Space.Small))
        }
    } else {
        Column(Modifier.padding(inset).heightIn(min = BandHeight)) {
            BackButton(onBack)
            BandTitle(title, Modifier.padding(start = Space.ScreenEdge, top = TitleBelow, end = PeekRoom, bottom = Space.XLarge))
        }
    }
}

/** Only what a turned window keeps clear at its sides. */
@Composable
private fun PaddingValues.sides(): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(start = calculateStartPadding(direction), end = calculateEndPadding(direction))
}

@Composable
private fun BandTitle(title: String, modifier: Modifier) =
    Text(title, style = OpenTuneType.Title, color = NightColours.Words, modifier = modifier.semantics { heading() })

@Composable
private fun BackButton(onBack: (() -> Unit)?, modifier: Modifier = Modifier) {
    Box(modifier.padding(start = Space.Small, top = Space.Small)) {
        if (onBack != null) RoundButton(R.drawable.ic_back, stringResource(R.string.settings_back), onBack, tint = NightColours.Words)
    }
}

/** Touched, it is pleased. TalkBack isn't told: it does nothing for the settings. */
private fun Modifier.petting(mascot: MascotState): Modifier = pointerInput(mascot) { detectTapGestures { mascot.react(Gesture.HAPPY) } }

/** The night ends in a large curve, as the dock and panels do. */
private val NightShape = RoundedCornerShape(bottomStart = Corner.Panel, bottomEnd = Corner.Panel)

/** At the side of a turned window it is round at its end. */
private val SideNightShape = RoundedCornerShape(topEnd = Corner.Panel, bottomEnd = Corner.Panel)
private val BandShape = RoundedCornerShape(bottomStart = Corner.Dock, bottomEnd = Corner.Dock)
private val FeetAbove = 22.dp
private val BandHeight: Dp = 140.dp
private val PeekHeight = 176.dp
private val LowBandHeight = 84.dp
private val LowPeekHeight = 118.dp
private val BelowTheTitle = 60.dp
private val BesideBack = 60.dp
private val PeekRoom = 164.dp
private val TitleBelow = 14.dp
private const val BELOW_THE_EDGE = 0.29f
