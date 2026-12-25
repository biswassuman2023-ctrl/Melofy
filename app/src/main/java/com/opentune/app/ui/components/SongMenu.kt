package com.opentune.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.opentune.app.R
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.shell.LocalShellOverlay
import com.opentune.app.ui.shell.OverTheAppUntilGone
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Where in the menu an action stands: at the top as a picture, or in one of the groups under it. */
enum class ActionPlace { QUICK, PLAY, MORE, REMOVE }

/**
 * One thing a song's menu can do. [label] says all of it, and is what TalkBack reads. Where there is
 * little room [short] is shown instead; [note] stands at the end of its row. While it isn't [ready],
 * Melofy is still reading which of two things it is: it keeps its place, and can't be chosen.
 */
@Immutable
data class SongAction(
    @param:DrawableRes val icon: Int,
    val label: String,
    val place: ActionPlace = ActionPlace.MORE,
    val short: String? = null,
    val note: String? = null,
    val ready: Boolean = true,
    val onClick: () -> Unit,
)

/** What can be done with a song in Search: play it now, next, or at the end of the queue. */
@Composable
fun searchSongActions(onPlayNow: () -> Unit, onPlayNext: () -> Unit, onAddToQueue: () -> Unit): List<SongAction> = listOf(
    SongAction(R.drawable.ic_play, stringResource(R.string.song_menu_play_now), ActionPlace.PLAY, onClick = onPlayNow),
    SongAction(R.drawable.ic_play_next, stringResource(R.string.song_menu_play_next), ActionPlace.PLAY, onClick = onPlayNext),
    SongAction(R.drawable.ic_add_to_queue, stringResource(R.string.song_menu_add_to_queue), ActionPlace.PLAY, onClick = onAddToQueue),
)

/**
 * The one menu for songs, and for the lists they are in: a pane of smoked glass that really blurs
 * what lies behind it, grown out of the button that opened it and going back into it. Keeping the song
 * stands at the top as pictures; under it, parted by fine lines, playing it, the rest, and last, in the
 * error colour, taking something away. Choosing one closes it; so does Back or a tap outside. [title]
 * is only said by TalkBack, because the song itself stays to be seen beside its menu. Without an
 * [anchor] (the song's place on screen) it floats at the bottom.
 */
@Composable
fun SongMenu(title: String, actions: List<SongAction>, onDismiss: () -> Unit, anchor: Rect? = null) {
    val overlay = LocalShellOverlay.current
    if (overlay != null) {
        overlay.OverTheAppUntilGone { here, onGone -> FloatingMenu(title, actions, anchor, here, onDismiss, onGone) }
        return
    }
    // A screen by itself, as in tests: in a window of its own, where there is nothing to blur.
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
        }
        FloatingMenu(title, actions, anchor, here = true, onDismiss, onGone = {})
    }
}

/** Once it is no longer [here] it only plays its way out, and can't be touched or read. */
@Composable
private fun FloatingMenu(title: String, actions: List<SongAction>, anchor: Rect?, here: Boolean, onDismiss: () -> Unit, onGone: () -> Unit) {
    val lessMotion = OpenTuneTheme.effects.lessMotion
    val scrim = if (OpenTuneTheme.colors.isDark) ScrimDark else ScrimLight
    val appear = remember { Animatable(0f) }
    val allReady by rememberUpdatedState(actions.all { it.ready })
    LaunchedEffect(here) {
        if (here) {
            // It is built first, so that the movement is seen from its beginning, and nothing in it
            // changes its place once it is seen.
            repeat(FRAMES_TO_BUILD) { withFrameNanos { } }
            withTimeoutOrNull(LONGEST_WAIT) { snapshotFlow { allReady }.first { it } }
            withFrameNanos { }
            appear.animateTo(1f, tween(if (lessMotion) Motion.LESS_MOTION_FADE else OPEN, easing = LinearOutSlowInEasing))
        } else {
            appear.animateTo(0f, tween(CLOSE, easing = FastOutSlowInEasing))
            onGone()
        }
    }
    BackHandler(enabled = here, onBack = onDismiss)
    val panelTitle = stringResource(R.string.song_menu_title, title)
    var origin by remember { mutableStateOf(Offset.Zero) }
    val insets = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    val rtl = direction == LayoutDirection.Rtl
    Layout(
        content = {
            GlassSurface(
                GlassKind.SMOKE,
                PanelShape,
                // A tap on the panel itself closes nothing.
                Modifier.semantics { paneTitle = panelTitle }.pointerInput(Unit) { detectTapGestures { } },
            ) {
                MenuContent(actions) { action ->
                    onDismiss()
                    action.onClick()
                }
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionOnScreen() }
            .drawBehind { drawRect(scrim, alpha = appear.value) }
            .then(if (here) Modifier.pointerInput(onDismiss) { detectTapGestures { onDismiss() } } else Modifier.clearAndSetSemantics { }),
    ) { measurables, constraints ->
        val inset = SheetInset.roundToPx()
        val top = insets.getTop(this) + inset
        val bottom = constraints.maxHeight - insets.getBottom(this) - SheetLift.roundToPx()
        val left = insets.getLeft(this, direction) + inset
        val right = constraints.maxWidth - insets.getRight(this, direction) - inset
        val width = minOf(right - left, MenuWidth.roundToPx()).coerceAtLeast(0)
        val panel = measurables.first().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = (bottom - top).coerceAtLeast(0)))
        val place = placeMenu(anchor?.translate(-origin), panel.height, top, bottom, Gap.roundToPx())
        val x = if (rtl) left else right - width
        // Its button is where it comes from and where it goes, whichever side of it there was room on.
        val button = anchor?.translate(-origin)?.center ?: Offset(x + width / 2f, bottom.toFloat())
        val pivot = TransformOrigin((button.x - x) / width.coerceAtLeast(1), (button.y - place) / panel.height.coerceAtLeast(1))
        layout(constraints.maxWidth, constraints.maxHeight) {
            panel.placeWithLayer(x, place) {
                val shown = appear.value
                alpha = shown
                if (!lessMotion) {
                    scaleX = GROW_FROM + (1f - GROW_FROM) * shown
                    scaleY = scaleX
                }
                transformOrigin = pivot
            }
        }
    }
}

/** Where the menu goes: below the song if it fits, else above it, else as low as it fits. */
private fun placeMenu(anchor: Rect?, height: Int, top: Int, bottom: Int, gap: Int): Int {
    if (anchor == null) return bottom - height
    val below = anchor.bottom.toInt() + gap
    if (below + height <= bottom) return below
    val above = anchor.top.toInt() - gap - height
    if (above >= top) return above
    return (bottom - height).coerceAtLeast(top)
}

@Composable
private fun MenuContent(actions: List<SongAction>, onChoose: (SongAction) -> Unit) {
    val groups = ActionPlace.entries.map { place -> place to actions.filter { it.place == place } }.filter { it.second.isNotEmpty() }
    // Turned on its side, or with large text, they may not all fit: then they scroll.
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = GroupGap)) {
        groups.forEachIndexed { index, (place, group) ->
            if (index > 0) {
                Box(Modifier.padding(horizontal = Space.XLarge, vertical = GroupGap).fillMaxWidth().height(1.dp).background(OpenTuneTheme.colors.text.copy(alpha = LINE)))
            }
            if (place == ActionPlace.QUICK) {
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.Medium)) { group.forEach { QuickAction(it, Modifier.weight(1f)) { onChoose(it) } } }
            } else {
                group.forEach { MenuRow(it, takesAway = place == ActionPlace.REMOVE) { onChoose(it) } }
            }
        }
    }
}

/** A picture over one word. */
@Composable
private fun QuickAction(action: SongAction, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier = modifier
        .alpha(if (action.ready) 1f else NOT_READY)
        .clip(ItemShape)
        .clickable(interactionSource = null, indication = ItemPress, enabled = action.ready, role = Role.Button, onClick = onClick)
        .padding(horizontal = Space.XSmall, vertical = Space.Medium),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Space.Small),
) {
    Icon(painterResource(action.icon), null, Modifier.size(QuickIcon), tint = OpenTuneTheme.colors.text)
    Text(
        action.short ?: action.label,
        Modifier.clearAndSetSemantics { text = AnnotatedString(action.label) },
        style = OpenTuneType.Message,
        color = OpenTuneTheme.colors.text,
        textAlign = TextAlign.Center,
        maxLines = 2,
    )
}

@Composable
private fun MenuRow(action: SongAction, takesAway: Boolean, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val ink = if (takesAway) colors.error else colors.text
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.Small)
            .heightIn(min = ItemHeight)
            .clip(ItemShape)
            .clickable(interactionSource = null, indication = ItemPress, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.Large, vertical = Space.XSmall),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(action.icon), null, Modifier.size(ControlSize.Icon), tint = ink)
        Text(
            action.short ?: action.label,
            Modifier.weight(1f).then(if (action.short == null) Modifier else Modifier.clearAndSetSemantics { text = AnnotatedString(action.label) }),
            style = RowText,
            color = ink,
        )
        action.note?.let { Text(it, Modifier.clearAndSetSemantics { }, style = OpenTuneType.Action, color = colors.error) }
    }
}

private val RowText = OpenTuneType.Recent.copy(fontSize = 17.sp, lineHeight = 23.sp, letterSpacing = 0.sp)
private val ItemHeight = 52.dp
private val ItemShape = RoundedCornerShape(20.dp)
private val ItemPress = PressIndication(ItemShape)
private val QuickIcon = 28.dp
private val GroupGap = 10.dp
private const val LINE = 0.14f

/** The panel floats 12 from the screen's edges and the navigation bar; 8 from its song. */
private val SheetInset = 12.dp
private val SheetLift = 12.dp
private val Gap = 8.dp
private val MenuWidth = 300.dp
private val PanelShape = RoundedCornerShape(34.dp)
private val ScrimDark = Color.Black.copy(alpha = 0.40f)
private val ScrimLight = Color.Black.copy(alpha = 0.20f)
private const val GROW_FROM = 0.9f
private const val OPEN = 220
private const val CLOSE = 160

private const val FRAMES_TO_BUILD = 2

/** The longest it waits to know everything it offers, in milliseconds. */
private const val LONGEST_WAIT = 250L
private const val NOT_READY = 0.4f
