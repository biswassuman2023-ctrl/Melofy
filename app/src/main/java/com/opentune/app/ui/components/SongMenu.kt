package com.opentune.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.opentune.app.R
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** One thing a song's menu can do. */
@Immutable
data class SongAction(@param:DrawableRes val icon: Int, val label: String, val onClick: () -> Unit)

/** What can be done with a song in Search: play it now, next, or at the end of the queue. */
@Composable
fun searchSongActions(onPlayNow: () -> Unit, onPlayNext: () -> Unit, onAddToQueue: () -> Unit): List<SongAction> = listOf(
    SongAction(R.drawable.ic_play, stringResource(R.string.song_menu_play_now), onPlayNow),
    SongAction(R.drawable.ic_play_next, stringResource(R.string.song_menu_play_next), onPlayNext),
    SongAction(R.drawable.ic_add_to_queue, stringResource(R.string.song_menu_add_to_queue), onAddToQueue),
)

/**
 * A song's menu, opening beside the song it belongs to: a compact floating panel just below the
 * song (or above it, when the song is low on the screen), growing from its corner, the rest of the
 * screen dimmed behind it. Without an [anchor] (the song's place on screen) it floats at the
 * bottom. The panel is solid, very slightly translucent where panels may be glass, with a rim lit
 * from above; in the light theme it casts a soft shadow, in the dark one it stands out by being
 * lighter (a shadow on dark reads as a glow). It shows the song, then [actions]; choosing one
 * closes it. Back or a tap outside closes it too.
 */
@Composable
fun SongMenu(
    title: String,
    artist: String?,
    coverUrl: String?,
    actions: List<SongAction>,
    onDismiss: () -> Unit,
    anchor: Rect? = null,
) {
    val colors = OpenTuneTheme.colors
    val effects = OpenTuneTheme.effects
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, if (effects.lessMotion) tween(Motion.LESS_MOTION_FADE) else spring(Spring.DampingRatioNoBouncy, OPEN_STIFFNESS))
    }
    val panelTitle = stringResource(R.string.song_menu_title, title)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
        }
        var origin by remember { mutableStateOf(Offset.Zero) }
        val insets = WindowInsets.safeDrawing
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Layout(
            content = { Panel(title, artist, coverUrl, actions, onDismiss, Modifier.semantics { paneTitle = panelTitle }) },
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { origin = it.positionOnScreen() }
                .drawBehind { drawRect(colors.shade.copy(alpha = SCRIM * appear.value)) }
                .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
        ) { measurables, constraints ->
            val inset = SheetInset.roundToPx()
            val top = insets.getTop(this) + inset
            val bottom = constraints.maxHeight - insets.getBottom(this) - SheetLift.roundToPx()
            val width = if (anchor == null) constraints.maxWidth - inset * 2 else minOf(constraints.maxWidth - inset * 2, MenuWidth.roundToPx())
            val panel = measurables.first().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = (bottom - top).coerceAtLeast(0)))
            val place = placeMenu(anchor?.translate(-origin), panel.height, top, bottom, Gap.roundToPx())
            val x = constraints.maxWidth - inset - width
            layout(constraints.maxWidth, constraints.maxHeight) {
                panel.placeRelativeWithLayer(x, place.y) {
                    val shown = appear.value
                    alpha = shown
                    if (!effects.lessMotion) {
                        scaleX = GROW_FROM + (1f - GROW_FROM) * shown
                        scaleY = scaleX
                    }
                    transformOrigin = TransformOrigin(if (rtl) 0f else 1f, if (place.below) 0f else 1f)
                }
            }
        }
    }
}

/** Where the menu goes: below the song if it fits, else above it, else as low as it fits. */
private fun placeMenu(anchor: Rect?, height: Int, top: Int, bottom: Int, gap: Int): MenuPlace {
    if (anchor == null) return MenuPlace(bottom - height, below = false)
    val below = anchor.bottom.toInt() + gap
    if (below + height <= bottom) return MenuPlace(below, below = true)
    val above = anchor.top.toInt() - gap - height
    if (above >= top) return MenuPlace(above, below = false)
    return MenuPlace((bottom - height).coerceAtLeast(top), below = false)
}

private class MenuPlace(val y: Int, val below: Boolean)

@Composable
private fun Panel(
    title: String,
    artist: String?,
    coverUrl: String?,
    actions: List<SongAction>,
    onDismiss: () -> Unit,
    modifier: Modifier,
) {
    val colors = OpenTuneTheme.colors
    val glass = !OpenTuneTheme.effects.solidPanels
    val lifted = if (colors.isDark) Modifier else Modifier.shadow(PanelShadow, PanelShape, ambientColor = colors.shade, spotColor = colors.shade)
    val rim = Brush.verticalGradient(0f to (if (colors.isDark) RimDark else RimLight), RIM_FADE to colors.solidEdge)
    Column(
        modifier
            .then(lifted)
            .background(colors.solid.copy(alpha = if (glass) PANEL_ALPHA else 1f), PanelShape)
            .border(1.dp, rim, PanelShape)
            .pointerInput(Unit) { detectTapGestures { } } // a tap on the panel itself closes nothing
            .padding(vertical = ItemInset),
    ) {
        Row(
            modifier = Modifier.padding(start = Space.Medium + ItemInset, end = Space.Large, top = Space.Small, bottom = Space.Medium),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(coverUrl, artist ?: title, Modifier.size(HeaderCover).clip(CoverShape).border(1.dp, colors.hairline, CoverShape))
            Column(Modifier.weight(1f)) {
                SongText(title, OpenTuneType.Song, color = colors.text)
                artist?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary) }
            }
        }
        Box(Modifier.padding(horizontal = Space.Large).fillMaxWidth().height(1.dp).background(colors.hairline))
        Spacer(Modifier.height(ItemInset))
        // Turned on its side, or with large text, they may not all fit: then they scroll under the song.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            actions.forEach { action ->
                MenuItem(action) {
                    onDismiss()
                    action.onClick()
                }
            }
        }
    }
}

@Composable
private fun MenuItem(action: SongAction, onClick: () -> Unit) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = ItemInset)
        .heightIn(min = ItemHeight)
        .clip(ItemShape)
        .clickable(interactionSource = null, indication = ItemPress, role = Role.Button, onClick = onClick)
        .padding(horizontal = Space.Medium),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(action.icon), null, Modifier.size(ControlSize.Icon).clearAndSetSemantics { }, tint = OpenTuneTheme.colors.textSecondary)
    Text(action.label, style = OpenTuneType.Recent, color = OpenTuneTheme.colors.text)
}

private val ItemHeight = 52.dp
private val ItemInset = 8.dp
private val ItemShape = RoundedCornerShape(16.dp)
private val ItemPress = PressIndication(ItemShape)
private val CoverShape = RoundedCornerShape(8.dp)
private val HeaderCover = 44.dp

/** The panel floats 10 from the screen's edges and 12 above the navigation bar; 8 from its song. */
private val SheetInset = 10.dp
private val SheetLift = 12.dp
private val Gap = 8.dp
private val MenuWidth = 296.dp
private val PanelShape = RoundedCornerShape(Corner.Slab)
private val PanelShadow = 28.dp
private val RimDark = Color.White.copy(alpha = 0.22f)
private val RimLight = Color.White
private const val RIM_FADE = 0.4f
private const val PANEL_ALPHA = 0.94f
private const val SCRIM = 0.5f
private const val GROW_FROM = 0.9f
private const val OPEN_STIFFNESS = 700f
