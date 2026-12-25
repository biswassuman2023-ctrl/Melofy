package com.opentune.app.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideOut
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.domain.model.SongId
import com.opentune.app.ui.components.MessageHost
import com.opentune.app.ui.feature.library.LibraryNotice
import com.opentune.app.ui.feature.nowplaying.PlayerLayer
import com.opentune.app.ui.feature.nowplaying.PlayerSheetState
import com.opentune.app.ui.feature.player.PlayerSong
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.glass.LocalBackdrop
import com.opentune.app.ui.glass.liveBackdrop
import com.opentune.app.ui.glass.rememberLiveBackdrop
import com.opentune.app.ui.light.AmbientBackground
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.rememberAmbientLight
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space

/** What the dock can do. [onOpen] is null where there is no player to open. */
@Immutable
class DockActions(
    val onTab: (TopLevelDestination) -> Unit,
    val onTogglePlay: () -> Unit,
    val onNext: () -> Unit,
    val onOpen: (() -> Unit)? = null,
)

/**
 * Everything that is always on screen: the cover's light at the back, the screen ([content]) in
 * front of it, then the dock and short messages. Wide windows have their tabs at the side.
 * [content] scrolls beneath the dock, and is given the room it must leave free at its edges.
 * Over it all, the player ([nowPlaying]) opens out of the dock as [sheet] says; once it covers the
 * screen, what lies behind is hidden from TalkBack too. A screen may float something over all of it
 * ([OverTheApp]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppShell(
    player: PlayerUiState,
    progress: () -> Float,
    light: CoverLight?,
    tab: TopLevelDestination?,
    actions: DockActions,
    messages: SnackbarHostState,
    modifier: Modifier = Modifier,
    keyboardOpen: Boolean = WindowInsets.isImeVisible,
    /** False on the pages Settings opens: no dock and no rail. */
    withDock: Boolean = true,
    sheet: PlayerSheetState? = null,
    nowPlaying: (@Composable () -> Unit)? = null,
    content: @Composable (ShellPadding) -> Unit,
) {
    val backdrop = rememberLiveBackdrop()
    val everything = rememberLiveBackdrop(once = true)
    var dockHeight by remember { mutableIntStateOf(0) }
    val dockCover = remember { mutableStateOf<Rect?>(null) }
    val covered = sheet?.isCovering == true
    val overlay = remember { ShellOverlay() }
    val hidden = covered || overlay.covers
    val playerShown = sheet?.isShown == true && player.song != null && nowPlaying != null
    CompositionLocalProvider(LocalContentColor provides OpenTuneTheme.colors.text) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val wide = maxWidth >= WideFrom
            // A turned phone: the dock gives the screen back some of its little height.
            val compact = maxWidth > maxHeight
            val gap = if (compact) CompactDockGap else DockGap
            val dockFits = !keyboardOpen && (!wide || player.song != null)
            val hasDock = withDock && dockFits
            val edges = shellEdges(keyboardOpen)
            val side = if (wide) RailRoom else 0.dp
            val dock = if (dockFits) gap + with(LocalDensity.current) { dockHeight.toDp() } else 0.dp
            // Both rooms are known at once, so a screen keeps its own while the dock comes or goes.
            val room = ShellPadding(
                withDock = edges.plus(start = side, bottom = dock + Space.XLarge),
                withoutDock = edges.plus(start = 0.dp, bottom = Space.XLarge),
                docked = withDock,
            )

            // Whatever floats over the app is glass over all of this, the dock and the player too.
            Box(Modifier.fillMaxSize().liveBackdrop(everything) { overlay.covers }) {
                AmbientBackground(rememberAmbientLight(light), Modifier.fillMaxSize().liveBackdrop(backdrop).hiddenIf(hidden)) {
                    CompositionLocalProvider(LocalShellOverlay provides overlay) { content(room) }
                }
                CompositionLocalProvider(LocalBackdrop provides backdrop) {
                    if (wide) {
                        ComesAndGoes(withDock, Modifier.align(Alignment.CenterStart).padding(edges).padding(start = DockSide).hiddenIf(hidden), sideways = true) {
                            WideRail(tab, actions.onTab)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(edges.plus(start = side, bottom = gap))
                            .widthIn(max = if (wide) WidestDock else Dp.Infinity),
                        verticalArrangement = Arrangement.spacedBy(Space.Medium),
                    ) {
                        if (!covered) MessageHost(messages, Modifier.padding(horizontal = Space.GlassEdge))
                        // The keyboard takes the dock's place at once; a page without a dock lets it leave.
                        if (dockFits && !covered) ComesAndGoes(hasDock) {
                            Dock(
                                player = player,
                                progress = progress,
                                tab = tab,
                                actions = actions,
                                hasTabs = !wide,
                                modifier = Modifier
                                    .padding(horizontal = DockSide)
                                    .testTag(DOCK_TAG)
                                    .hiddenIf(overlay.covers)
                                    .onSizeChanged { dockHeight = it.height }
                                    .graphicsLayer { alpha = 1f - ((sheet?.progress ?: 0f) * DOCK_FADE).coerceAtMost(1f) },
                                openGesture = sheet?.let { Modifier.opensByDragging(it) } ?: Modifier,
                                coverHidden = playerShown,
                                onCoverPlaced = { dockCover.value = it },
                                compact = compact,
                            )
                        }
                    }
                }
                if (playerShown && sheet != null && nowPlaying != null) {
                    PlayerLayer(sheet, from = { dockCover.value }) {
                        CompositionLocalProvider(LocalShellOverlay provides overlay) {
                            Box(Modifier.fillMaxSize().hiddenIf(overlay.covers)) { nowPlaying() }
                        }
                    }
                }
                // Over the open player (and its queue) messages are drawn above it, not under it.
                if (covered) {
                    MessageHost(
                        messages,
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(edges.plus(start = side, bottom = gap + messageLift(sheet, gap)))
                            .widthIn(max = if (wide) WidestDock else Dp.Infinity)
                            .padding(horizontal = Space.GlassEdge),
                    )
                }
            }
            CompositionLocalProvider(LocalBackdrop provides everything) { overlay.Content() }
        }
    }
    if (sheet != null) ClosesWithoutASong(sheet, player)
}

/** A player with nothing to play goes back into the dock: the queue was cleared, from here or elsewhere. */
@Composable
private fun ClosesWithoutASong(sheet: PlayerSheetState, player: PlayerUiState) {
    val effects = OpenTuneTheme.effects
    val empty = player.song == null
    LaunchedEffect(empty) {
        if (empty && sheet.isOpen) sheet.close(effects)
    }
}

/** A finger pulling the dock's song up opens the player under it. */
@Composable
private fun Modifier.opensByDragging(sheet: PlayerSheetState): Modifier {
    val effects = OpenTuneTheme.effects
    return draggable(
        state = rememberDraggableState { sheet.dragBy(-it) },
        orientation = Orientation.Vertical,
        onDragStarted = { sheet.startDrag() },
        onDragStopped = { velocity -> sheet.release(-velocity, effects) },
    )
}

/** Short messages sit above the controls of the open player (the queue opens above them), or of the lyrics over it. */
@Composable
private fun messageLift(sheet: PlayerSheetState?, gap: Dp): Dp {
    val top = (if (sheet?.lyricsOpen == true) sheet.lyricsControlsTop else sheet?.controlsTop) ?: return 0.dp
    val density = LocalDensity.current
    val height = LocalWindowInfo.current.containerSize.height
    val navigation = WindowInsets.systemBars.getBottom(density)
    return with(density) { (height - top - navigation).toDp() } - gap + Space.Medium
}

/**
 * The dock or the rail leaving the screen by its nearest edge for a page without them, and coming
 * back: a short fade with less motion.
 */
@Composable
private fun ComesAndGoes(here: Boolean, modifier: Modifier = Modifier, sideways: Boolean = false, content: @Composable () -> Unit) {
    val less = OpenTuneTheme.effects.lessMotion
    val towardsStart = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1 else -1
    val away = { size: IntSize -> if (sideways) IntOffset(towardsStart * size.width, 0) else IntOffset(0, size.height) }
    val fadeIn = fadeIn(tween(if (less) Motion.TAB_FADE else Motion.DOCK_RETURN))
    val fadeOut = fadeOut(tween(if (less) Motion.TAB_FADE else Motion.DOCK_LEAVE))
    AnimatedVisibility(
        visible = here,
        modifier = modifier,
        enter = if (less) fadeIn else fadeIn + slideIn(tween(Motion.DOCK_RETURN, easing = LinearOutSlowInEasing), away),
        exit = if (less) fadeOut else fadeOut + slideOut(tween(Motion.DOCK_LEAVE, easing = FastOutSlowInEasing), away),
        label = "dock",
    ) {
        // On its way out it can't be pressed or read any more.
        Box(if (here) Modifier else Modifier.clearAndSetSemantics { }) { content() }
    }
}

/**
 * The room a screen must leave free at its edges: [withDock], [withoutDock] on pages that have none.
 * Used as a plain padding it is the one for what is on screen now.
 */
class ShellPadding(val withDock: PaddingValues, val withoutDock: PaddingValues, docked: Boolean) :
    PaddingValues by (if (docked) withDock else withoutDock)

private fun Modifier.hiddenIf(hidden: Boolean): Modifier = if (hidden) clearAndSetSemantics { } else this

/** The room that the phone's own bars, its camera and an open keyboard take up. */
@Composable
private fun shellEdges(keyboardOpen: Boolean): PaddingValues {
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    return (if (keyboardOpen) bars.union(WindowInsets.ime) else bars).asPaddingValues()
}

@Composable
private fun PaddingValues.plus(start: Dp, bottom: Dp): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(direction) + start,
        top = calculateTopPadding(),
        end = calculateEndPadding(direction),
        bottom = calculateBottomPadding() + bottom,
    )
}

/** How much faster than the player opens the dock fades away. */
private const val DOCK_FADE = 4f

/** For tests to find the dock by. */
internal const val DOCK_TAG = "dock"

/** From the dock to the sides, and to the phone's navigation bar. */
private val DockSide = 12.dp
private val DockGap = 8.dp
private val CompactDockGap = 8.dp

/** From here on the tabs have a rail at the side, and the dock holds only the song. */
private val WideFrom = 600.dp
private val RailRoom = DockSide + RailWidth
private val WidestDock = 560.dp + DockSide * 2

@Preview(showSystemUi = true)
@Composable
private fun AppShellPreview() = ShellPreview(PlayerUiState(PreviewSong, canSkipNext = true))

@Preview(showSystemUi = true)
@Composable
private fun NothingQueuedPreview() = ShellPreview(PlayerUiState())

@Preview(widthDp = 860, heightDp = 400)
@Composable
private fun WideShellPreview() = ShellPreview(PlayerUiState(PreviewSong, canSkipNext = true))

@Composable
private fun ShellPreview(player: PlayerUiState) = OpenTuneTheme {
    AppShell(
        player = player,
        progress = { 0.4f },
        light = null,
        tab = TopLevelDestination.HOME,
        actions = DockActions({}, {}, {}),
        messages = remember { SnackbarHostState() },
    ) { padding -> LibraryNotice("Nothing saved yet", "A screen goes here.", Modifier.padding(padding)) }
}

private val PreviewSong = PlayerSong(SongId("preview"), "Night Bus Home", "Low Signal", coverUrl = null)
