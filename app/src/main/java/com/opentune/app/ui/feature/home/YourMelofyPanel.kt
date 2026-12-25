package com.opentune.app.ui.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.AccountState
import com.opentune.app.ui.feature.account.AccountActions
import com.opentune.app.ui.feature.account.AccountUi
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.shell.OverTheApp
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space

/** Where the panel's rows lead. */
internal class YourMelofyLinks(val onLibrary: () -> Unit, val onLibraryFiles: () -> Unit, val onSettings: () -> Unit)

/**
 * The account switcher: who is signed in, adding and managing accounts, Settings, and what is kept on
 * this phone. A pane of smoked glass over the whole app, blurring what really lies behind it, which
 * is dimmed. It grows out of the picture that opened it and goes back into it. Once [visible] is
 * false it only plays its way out, and can't be touched or read. [kept] is null until the library
 * has answered.
 */
@Composable
internal fun YourMelofyPanel(
    visible: Boolean,
    kept: YourMelofy?,
    links: YourMelofyLinks,
    onDismiss: () -> Unit,
    account: AccountUi = AccountUi(AccountState.NotSetUp),
    accountActions: AccountActions = AccountActions(),
) = OverTheApp(covers = visible) {
    LaunchedEffect(visible) { if (visible) accountActions.onOpened() }
    val effects = OpenTuneTheme.effects
    val appear = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        // It is built first, so that the movement is seen from its beginning.
        if (visible) repeat(2) { withFrameNanos { } }
        when {
            !visible -> appear.animateTo(0f, tween(CLOSE, easing = FastOutLinearInEasing))
            effects.lessMotion -> appear.animateTo(1f, tween(Motion.LESS_MOTION_FADE))
            else -> appear.animateTo(1f, spring(Spring.DampingRatioNoBouncy, OPEN_STIFFNESS))
        }
    }
    val leaving by remember { derivedStateOf { appear.value > 0f } }
    if (visible || leaving) Panel(visible, { appear.value }, onDismiss) {
        YourMelofyContent(kept, links, onDismiss, Modifier, account, accountActions)
    }
}

/** The pane at the top of the window, at its end, over a dimmed app; [shown] is how far it has come, 0 to 1. */
@Composable
private fun Panel(visible: Boolean, shown: () -> Float, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val title = stringResource(R.string.accounts_title)
    val scrim = if (OpenTuneTheme.colors.isDark) ScrimDark else ScrimLight
    val lessMotion = OpenTuneTheme.effects.lessMotion
    val insets = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    val rtl = direction == LayoutDirection.Rtl
    BackHandler(enabled = visible, onBack = onDismiss)
    Layout(
        content = {
            GlassSurface(
                GlassKind.SMOKE,
                PanelShape,
                // A tap on the panel itself closes nothing.
                Modifier.semantics { paneTitle = title }.pointerInput(Unit) { detectTapGestures { } },
            ) { content() }
        },
        modifier = Modifier
            .fillMaxSize()
            .then(if (visible) Modifier.pointerInput(onDismiss) { detectTapGestures { onDismiss() } } else Modifier.clearAndSetSemantics { })
            .drawBehind { drawRect(scrim, alpha = shown().coerceIn(0f, 1f)) },
    ) { measurables, constraints ->
        val edge = Space.Medium.roundToPx()
        val left = insets.getLeft(this, direction)
        val right = insets.getRight(this, direction)
        val top = insets.getTop(this) + Space.XSmall.roundToPx()
        val bottom = constraints.maxHeight - insets.getBottom(this) - Space.Medium.roundToPx()
        val width = (constraints.maxWidth - left - right - edge * 2).coerceIn(0, PanelMost.roundToPx())
        val panel = measurables.first().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = (bottom - top).coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            panel.placeWithLayer(if (rtl) left + edge else constraints.maxWidth - right - edge - width, top) {
                val part = shown()
                alpha = (part * FADES_FASTER).coerceIn(0f, 1f)
                if (!lessMotion) {
                    scaleX = GROW_FROM + (1f - GROW_FROM) * part
                    scaleY = scaleX
                }
                transformOrigin = TransformOrigin(if (rtl) 0.06f else 0.94f, 0f)
            }
        }
    }
}

private const val CLOSE = 170
private const val OPEN_STIFFNESS = 420f
private const val GROW_FROM = 0.88f

/** It is there before it has grown, so its glass is seen to open and not to fade. */
private const val FADES_FASTER = 1.6f
private val ScrimDark = Color.Black.copy(alpha = 0.58f)
private val ScrimLight = Color.Black.copy(alpha = 0.32f)
private val PanelMost = 420.dp
private val PanelShape = RoundedCornerShape(34.dp)
