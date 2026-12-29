package com.opentune.app.ui.feature.update

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import com.opentune.app.BuildConfig
import com.opentune.app.R
import com.opentune.app.domain.model.AppUpdate
import com.opentune.app.domain.model.UpdateProblem
import com.opentune.app.domain.model.UpdateStage
import com.opentune.app.domain.model.UpdateState
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.shell.OverTheApp
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import java.util.Locale

/** The card about a newer Melofy, over the whole app. [holdBack]: not now, something else is being looked at. */
@Composable
fun TellsOfUpdates(updates: UpdateViewModel, holdBack: Boolean) {
    val state by updates.state.collectAsStateWithLifecycle()
    val open by updates.isOpen.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state.stage, open) {
        // What was asked for goes straight on to Android's own question, once Melofy is in front.
        if (open && state.stage == UpdateStage.Ready) lifecycle.withResumed { if (updates.takeInstallWish()) updates.install() }
    }
    LifecycleResumeEffect(updates) {
        updates.cameBack()
        onPauseOrDispose { }
    }
    UpdateCard(
        visible = open && !holdBack && state.update != null,
        state = state,
        actions = remember(updates) { UpdateActions(updates::download, updates::install, updates::dismiss) },
    )
}

class UpdateActions(val onDownload: () -> Unit, val onInstall: () -> Unit, val onDismiss: () -> Unit)

@Composable
internal fun UpdateCard(visible: Boolean, state: UpdateState, actions: UpdateActions) = OverTheApp(covers = visible) {
    val effects = OpenTuneTheme.effects
    val appear = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) repeat(2) { withFrameNanos { } }
        when {
            !visible -> appear.animateTo(0f, tween(CLOSE, easing = FastOutLinearInEasing))
            effects.lessMotion -> appear.animateTo(1f, tween(Motion.LESS_MOTION_FADE))
            else -> appear.animateTo(1f, spring(Spring.DampingRatioNoBouncy, OPEN_STIFFNESS))
        }
    }
    val leaving by remember { derivedStateOf { appear.value > 0f } }
    if (visible || leaving) state.update?.let { update -> Card(visible, { appear.value }, actions.onDismiss) { CardContent(update, state.stage, actions) } }
}

/** A pane of glass at the foot of the window, over a dimmed app; [shown] is how far it has come, 0 to 1. */
@Composable
private fun Card(visible: Boolean, shown: () -> Float, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val title = stringResource(R.string.update_pane)
    val scrim = if (OpenTuneTheme.colors.isDark) ScrimDark else ScrimLight
    val lessMotion = OpenTuneTheme.effects.lessMotion
    val insets = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    BackHandler(enabled = visible, onBack = onDismiss)
    Layout(
        content = {
            GlassSurface(GlassKind.SMOKE, CardShape, Modifier.semantics { paneTitle = title }.pointerInput(Unit) { detectTapGestures { } }) { content() }
        },
        modifier = Modifier
            .fillMaxSize()
            .then(if (visible) Modifier.pointerInput(onDismiss) { detectTapGestures { onDismiss() } } else Modifier.clearAndSetSemantics { })
            .drawBehind { drawRect(scrim, alpha = shown().coerceIn(0f, 1f)) },
    ) { measurables, constraints ->
        val edge = Space.Medium.roundToPx()
        val left = insets.getLeft(this, direction)
        val right = insets.getRight(this, direction)
        val top = insets.getTop(this) + edge
        val bottom = constraints.maxHeight - insets.getBottom(this) - edge
        val room = constraints.maxWidth - left - right
        val width = (room - edge * 2).coerceIn(0, CardMost.roundToPx())
        val card = measurables.first().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = (bottom - top).coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            card.placeWithLayer(left + (room - width) / 2, bottom - card.height) {
                val part = shown()
                alpha = part.coerceIn(0f, 1f)
                if (!lessMotion) translationY = (1f - part) * RISE.toPx()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardContent(update: AppUpdate, stage: UpdateStage, actions: UpdateActions) {
    val colors = OpenTuneTheme.colors
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(Space.XLarge),
        verticalArrangement = Arrangement.spacedBy(Space.Medium),
    ) {
        Text(stringResource(R.string.update_title, update.version), style = OpenTuneType.Title, color = colors.text, modifier = Modifier.semantics { heading() })
        Text(
            stringResource(R.string.update_facts, BuildConfig.VERSION_NAME, megabytes(update.size)),
            style = OpenTuneType.Artist,
            color = colors.textSecondary,
        )
        update.notes.forEach { Text("•  $it", style = OpenTuneType.Body, color = colors.text) }
        Column(Modifier.padding(top = Space.Small).semantics { liveRegion = LiveRegionMode.Polite }) {
            when (stage) {
                UpdateStage.Offered -> Text(stringResource(R.string.update_how), style = OpenTuneType.Artist, color = colors.textSecondary)
                is UpdateStage.Downloading -> Progress(stage.part)
                UpdateStage.Ready -> Text(stringResource(R.string.update_ready), style = OpenTuneType.Artist, color = colors.textSecondary)
                is UpdateStage.Failed -> Text(stringResource(stage.problem.words), style = OpenTuneType.Artist, color = colors.error)
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = Space.Small),
            horizontalArrangement = Arrangement.spacedBy(Space.Medium),
            verticalArrangement = Arrangement.spacedBy(Space.Small),
        ) {
            when (stage) {
                UpdateStage.Offered -> MainButton(stringResource(R.string.update_action), actions.onDownload)
                is UpdateStage.Downloading -> Unit
                UpdateStage.Ready -> MainButton(stringResource(R.string.update_install), actions.onInstall)
                is UpdateStage.Failed -> MainButton(stringResource(R.string.update_again), actions.onDownload)
            }
            ChipButton(stringResource(if (stage is UpdateStage.Downloading) R.string.update_hide else R.string.update_later), actions.onDismiss, Modifier.align(Alignment.CenterVertically))
        }
    }
}

private val UpdateProblem.words: Int
    get() = when (this) {
        UpdateProblem.CONNECTION -> R.string.update_no_connection
        UpdateProblem.NO_SPACE -> R.string.update_no_space
        UpdateProblem.DAMAGED -> R.string.update_damaged
        UpdateProblem.INSTALLER -> R.string.update_no_installer
    }

@Composable
private fun Progress(part: Float) {
    val colors = OpenTuneTheme.colors
    val percent = (part * 100).toInt()
    // The line says every step to TalkBack only when it is asked for; the words stay the same.
    Text(stringResource(R.string.update_downloading), style = OpenTuneType.Artist, color = colors.text)
    Spacer(
        Modifier
            .fillMaxWidth()
            .padding(top = Space.Medium)
            .height(LINE)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f) }
            .drawBehind {
                val round = CornerRadius(size.height / 2)
                val done = size.width * part.coerceIn(0f, 1f)
                drawRoundRect(colors.hairline, cornerRadius = round)
                drawRoundRect(colors.light, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - done else 0f, 0f), Size(done, size.height), round)
            },
    )
    Text(
        stringResource(R.string.update_percent, percent),
        style = OpenTuneType.Label,
        color = colors.textSecondary,
        modifier = Modifier.padding(top = Space.Small).clearAndSetSemantics { },
    )
}

private fun megabytes(bytes: Long): String = String.format(Locale.getDefault(), "%.0f", (bytes / 1_000_000.0).coerceAtLeast(1.0))

private const val CLOSE = 170
private const val OPEN_STIFFNESS = 420f
private val RISE = 48.dp
private val LINE = 6.dp
private val CardMost = 460.dp
private val CardShape = RoundedCornerShape(34.dp)
private val ScrimDark = Color.Black.copy(alpha = 0.58f)
private val ScrimLight = Color.Black.copy(alpha = 0.32f)

@Preview(widthDp = 390, heightDp = 700)
@Composable
private fun UpdateCardPreview() = OpenTuneTheme {
    val update = AppUpdate("1.2", listOf("Something new", "Something better"), 11_000_000)
    UpdateCard(true, UpdateState(update = update, stage = UpdateStage.Downloading(0.4f)), UpdateActions({}, {}, {}))
}
