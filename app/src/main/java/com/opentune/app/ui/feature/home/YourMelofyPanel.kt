package com.opentune.app.ui.feature.home

import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.opentune.app.R
import com.opentune.app.domain.model.AccountState
import com.opentune.app.ui.feature.account.AccountActions
import com.opentune.app.ui.feature.account.AccountUi
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space
import kotlin.math.roundToInt

/** Where the panel's rows lead. */
internal class YourMelofyLinks(val onLibrary: () -> Unit, val onLibraryFiles: () -> Unit, val onSettings: () -> Unit)

/**
 * "Your Melofy": the user's account ([account]), what is kept on this phone, and the way to copies and
 * imports and to Settings. It floats under the round button that opened it,
 * growing out of it and going back into it, frosted with the [light] of the card in view. It stays
 * composed: once [visible] is false it only plays its way out, and can't be touched or read.
 * [kept] is null until the library has answered.
 */
@Composable
internal fun YourMelofyPanel(
    visible: Boolean,
    kept: YourMelofy?,
    links: YourMelofyLinks,
    onDismiss: () -> Unit,
    light: CoverLight? = null,
    account: AccountUi = AccountUi(AccountState.NotSetUp),
    accountActions: AccountActions = AccountActions(),
) {
    LaunchedEffect(visible) { if (visible) accountActions.onOpened() }
    val colors = OpenTuneTheme.colors
    val effects = OpenTuneTheme.effects
    val appear = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        // Its window is built first, so that the movement is seen from its beginning.
        if (visible) repeat(2) { withFrameNanos { } }
        when {
            !visible -> appear.animateTo(0f, tween(CLOSE))
            effects.lessMotion -> appear.animateTo(1f, tween(Motion.LESS_MOTION_FADE))
            else -> appear.animateTo(1f, spring(Spring.DampingRatioNoBouncy, OPEN_STIFFNESS))
        }
    }
    val leaving by remember { derivedStateOf { appear.value > 0f } }
    if (!visible && !leaving) return

    val title = stringResource(R.string.your_melofy)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
            if (visible) window?.clearFlags(UNTOUCHABLE) else window?.addFlags(UNTOUCHABLE)
        }
        val insets = WindowInsets.safeDrawing
        val direction = LocalLayoutDirection.current
        val rtl = direction == LayoutDirection.Rtl
        Layout(
            content = { YourMelofyContent(kept, links, onDismiss, Modifier.semantics { paneTitle = title }.panelSurface(light), account, accountActions) },
            modifier = Modifier
                .fillMaxSize()
                .then(if (visible) Modifier else Modifier.clearAndSetSemantics { })
                .drawBehind { drawRect(colors.shade.copy(alpha = SCRIM * appear.value)) }
                .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
        ) { measurables, constraints ->
            val edge = Space.GlassEdge.roundToPx()
            val left = insets.getLeft(this, direction)
            val right = insets.getRight(this, direction)
            val top = insets.getTop(this) + Space.Small.roundToPx()
            val bottom = constraints.maxHeight - insets.getBottom(this) - Space.Medium.roundToPx()
            val width = (constraints.maxWidth - left - right - edge * 2).coerceIn(0, PanelMost.roundToPx())
            val panel = measurables.first().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = (bottom - top).coerceAtLeast(0)))
            layout(constraints.maxWidth, constraints.maxHeight) {
                panel.placeWithLayer(if (rtl) left + edge else constraints.maxWidth - right - edge - width, top) {
                    val shown = appear.value
                    alpha = shown.coerceIn(0f, 1f)
                    if (!effects.lessMotion) {
                        scaleX = GROW_FROM + (1f - GROW_FROM) * shown
                        scaleY = scaleX
                    }
                    transformOrigin = TransformOrigin(if (rtl) 0f else 1f, 0f)
                }
            }
        }
    }
}

/**
 * The panel's frost: the cover's blurred light under the theme's solid colour, which keeps text
 * readable over any cover, with a rim lit from above. Plain colour with no cover or solid panels.
 */
@Composable
private fun Modifier.panelSurface(light: CoverLight?): Modifier {
    val colors = OpenTuneTheme.colors
    val picture = light?.picture?.takeUnless { OpenTuneTheme.effects.solidPanels }
    val lifted = if (colors.isDark) this else shadow(PanelShadow, PanelShape, ambientColor = colors.shade, spotColor = colors.shade)
    val rim = Brush.verticalGradient(0f to (if (colors.isDark) RimDark else Color.White), RIM_FADE to colors.solidEdge)
    return lifted
        .clip(PanelShape)
        .drawBehind {
            picture?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) }
            drawRect(colors.solid, alpha = if (picture != null) FROST else 1f)
        }
        .border(1.dp, rim, PanelShape)
        .pointerInput(Unit) { detectTapGestures { } } // a tap on the panel itself closes nothing
}

private const val UNTOUCHABLE = FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE
private const val CLOSE = 180
private const val OPEN_STIFFNESS = 600f
private const val GROW_FROM = 0.92f
private const val SCRIM = 0.55f
private const val FROST = 0.86f
private const val RIM_FADE = 0.4f
private val PanelMost = 420.dp
private val PanelShape = RoundedCornerShape(Corner.Dock)
private val PanelShadow = 28.dp
private val RimDark = Color.White.copy(alpha = 0.22f)
