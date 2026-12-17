package com.opentune.app.ui.feature.nowplaying

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.opentune.app.R
import com.opentune.app.playback.output.OutputDevice
import com.opentune.app.playback.sound.PlaybackSound
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.components.SongSaving
import com.opentune.app.ui.feature.lyrics.LyricLineButton
import com.opentune.app.ui.feature.lyrics.LyricsActions
import com.opentune.app.ui.feature.lyrics.LyricsSheet
import com.opentune.app.ui.feature.lyrics.LyricsStage
import com.opentune.app.ui.feature.lyrics.LyricsUiState
import com.opentune.app.ui.feature.player.PlayerActivity
import com.opentune.app.ui.feature.player.PlayerProgress
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.feature.queue.QueueActions
import com.opentune.app.ui.feature.queue.QueueSheet
import com.opentune.app.ui.feature.queue.QueueUiState
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverWithWaterline
import com.opentune.app.ui.light.rememberAmbientLight
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space
import kotlin.time.Duration

/** What the player's controls do. */
@Immutable
class NowPlayingActions(
    val onClose: () -> Unit,
    val onTogglePlay: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onShuffle: () -> Unit,
    val onRepeat: () -> Unit,
    val onSeek: (Duration) -> Unit,
    val onOutput: () -> Unit,
    val onSearchArtist: (String) -> Unit,
    val onClearQueue: () -> Unit,
    /** Without it the player has no star and its menu keeps nothing (previews). */
    val saving: SongSaving? = null,
    /** Without it the menu has no sleep timer and the details no format (previews). */
    val sound: PlaybackSound? = null,
)

/**
 * The full player: the cover edge to edge at the top, standing on its waterline, the seek rod on
 * that line, the song's name below it, and the control glass at the foot. Whatever doesn't fit
 * (large text, a short or turned screen) scrolls below the rod.
 */
@Composable
fun NowPlayingScreen(
    player: PlayerUiState,
    progress: () -> PlayerProgress,
    light: CoverLight?,
    output: OutputDevice?,
    actions: NowPlayingActions,
    sheet: PlayerSheetState,
    modifier: Modifier = Modifier,
    queue: QueueUiState? = null,
    queueActions: QueueActions? = null,
    lyrics: LyricsUiState? = null,
    lyricsActions: LyricsActions? = null,
) {
    val song = player.song ?: return
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    val queueShown = queueOpen && queue?.current != null
    val lyricsShown = lyricsOpen && lyrics?.isOn == true
    val openLyrics = { lyricsOpen = true }
    val ready = lyrics?.takeIf { it.songId == song.id }?.stage as? LyricsStage.Ready
    val ways = PlayerWays(
        covered = queueShown || lyricsShown,
        onQueue = if (queue != null && queueActions != null) ({ queueOpen = true }) else null,
        onLyrics = if (lyrics?.isOn == true && lyricsActions != null) openLyrics else null,
        line = if (ready != null && lyricsActions != null) LyricLineSource(lyrics, ready, lyricsActions, openLyrics) else null,
    )
    TellsTheSheet(sheet, queueShown, lyricsShown)
    if (sheet.queueAsked) {
        SideEffect {
            sheet.queueAsked = false
            if (ways.onQueue != null) {
                lyricsOpen = false
                queueOpen = true
            }
        }
    }
    val effects = OpenTuneTheme.effects
    val paneName = stringResource(R.string.player_pane)
    // The cover comes first; everything else appears in the last 22% of the way.
    val reveal: () -> Float = { if (effects.lessMotion) 1f else ((sheet.progress - REVEAL_FROM) / (1f - REVEAL_FROM)).coerceIn(0f, 1f) }
    BoxWithConstraints(modifier.fillMaxSize().semantics { paneTitle = paneName }) {
        if (maxWidth > maxHeight) {
            LandscapePlayer(player, progress, light, output, actions, sheet, reveal, ways, maxWidth, maxHeight)
        } else {
            PortraitPlayer(player, progress, light, output, actions, sheet, reveal, ways, maxWidth, maxHeight)
        }
        if (lyrics != null && lyricsActions != null) {
            OverThePlayer(lyricsShown) {
                LyricsSheet(lyrics, lyricsActions, player, progress, light, actions, { lyricsOpen = false }) { sheet.lyricsControlsTop = it }
            }
        }
        if (queue != null && queueActions != null) {
            OverThePlayer(queueShown) { QueueSheet(queue, { progress().fraction }, light, queueActions, { queueOpen = false }) }
        }
    }
}

/** The portrait player: the cover across the top, everything else below the rod. */
@Composable
private fun PortraitPlayer(
    player: PlayerUiState,
    progress: () -> PlayerProgress,
    light: CoverLight?,
    output: OutputDevice?,
    actions: NowPlayingActions,
    sheet: PlayerSheetState,
    reveal: () -> Float,
    ways: PlayerWays,
    width: Dp,
    height: Dp,
) {
    val song = player.song ?: return
    run {
        val metrics = playerMetrics(width, height, LocalDensity.current.fontScale)
        CoverWithWaterline(
            light = rememberAmbientLight(light),
            coverSize = metrics.side,
            cover = { Artwork(song.coverUrl, song.artist ?: song.title, Modifier.fillMaxSize()) },
            modifier = Modifier
                .fillMaxSize()
                .closesByDragging(sheet)
                .semantics { isTraversalGroup = true }
                // Under the open queue or lyrics the player is hidden from TalkBack.
                .then(if (ways.covered) Modifier.clearAndSetSemantics { } else Modifier),
            topShade = { sheet.progress },
        ) {
            CloseLens(
                actions.onClose,
                Modifier
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(Space.GlassEdge, Space.Small)
                    .graphicsLayer { alpha = reveal() }
                    .semantics { traversalIndex = 0f },
            )
            SeekRod(
                songId = song.id,
                progress = progress,
                onSeek = actions.onSeek,
                modifier = Modifier
                    .padding(top = metrics.side - ControlSize.Touch / 2)
                    .graphicsLayer { alpha = reveal() }
                    .semantics { traversalIndex = 2f },
            )
            BelowTheRod(player, progress, output, actions, sheet, metrics, reveal, ways, Modifier.padding(top = metrics.side + RodBlock))
        }
    }
}

/** The song's name and the control glass, kept apart; they scroll when they don't fit. */
@Composable
private fun BelowTheRod(
    player: PlayerUiState,
    progress: () -> PlayerProgress,
    output: OutputDevice?,
    actions: NowPlayingActions,
    sheet: PlayerSheetState,
    metrics: PlayerMetrics,
    reveal: () -> Float,
    ways: PlayerWays,
    modifier: Modifier,
) {
    val song = player.song ?: return
    val effects = OpenTuneTheme.effects
    val pull = remember(sheet, effects) { PullToClose(sheet, effects) }
    var menuAt by remember { mutableStateOf<Rect?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val room = maxHeight
        val bottomBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val line = ways.line?.takeIf { metrics.fitsLyricLine(room - bottomBar, LocalDensity.current.fontScale) }
        val titleGap by animateDpAsState(
            if (line != null) metrics.titleGap - LineLift else metrics.titleGap,
            Motion.fade(Motion.LYRIC_LIGHT, effects),
            label = "title",
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(pull)
                .verticalScroll(rememberScrollState())
                .graphicsLayer { alpha = reveal() }
                // Its name, artist and More come before the rod for TalkBack, the controls after it.
                .semantics { isTraversalGroup = false },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = room).windowInsetsPadding(WindowInsets.navigationBars),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                SongWords(
                    song = song,
                    activity = player.activity,
                    titleLines = metrics.titleLines,
                    saving = actions.saving,
                    onMore = { at -> menuAt = at; menuOpen = true },
                    modifier = Modifier.padding(top = titleGap).semantics { traversalIndex = 1f },
                )
                Column {
                    line?.let {
                        LyricLineButton(
                            state = it.state,
                            ready = it.ready,
                            actions = it.actions,
                            progress = progress,
                            playing = player.activity == PlayerActivity.PLAYING,
                            onOpen = it.onOpen,
                            modifier = Modifier
                                .padding(horizontal = Space.GlassEdge)
                                .startsNoClose(pull)
                                .semantics { traversalIndex = 2.5f },
                        )
                    }
                    ControlGlass(
                        player = player,
                        output = output,
                        actions = actions,
                        sizes = metrics.glass,
                        onQueue = ways.onQueue,
                        modifier = Modifier
                            .padding(
                                start = Space.GlassEdge,
                                end = Space.GlassEdge,
                                top = if (line != null) LineGap else Space.XLarge,
                                bottom = GlassLift,
                            )
                            .startsNoClose(pull)
                            .onGloballyPositioned { sheet.controlsTop = it.boundsInRoot().top }
                            .semantics { traversalIndex = 3f },
                    )
                }
            }
        }
    }
    if (menuOpen) {
        PlayerMore(
            song = song,
            anchor = menuAt,
            actions = actions,
            onDismiss = { menuOpen = false },
            onLyrics = ways.onLyrics,
        )
    }
}

@Composable
internal fun CloseLens(onClose: () -> Unit, modifier: Modifier) {
    GlassSurface(GlassKind.LENS, CircleShape, modifier.size(ControlSize.Touch), contentAlignment = Alignment.Center) {
        RoundButton(
            icon = R.drawable.ic_collapse,
            label = stringResource(R.string.player_close),
            onClick = onClose,
        )
    }
}

/** Dragging the cover or the background down shrinks the player back into the dock. */
@Composable
internal fun Modifier.closesByDragging(sheet: PlayerSheetState): Modifier {
    val effects = OpenTuneTheme.effects
    return draggable(
        state = rememberDraggableState { sheet.dragBy(-it) },
        orientation = Orientation.Vertical,
        onDragStarted = { sheet.startDrag() },
        onDragStopped = { velocity -> sheet.release(-velocity, effects) },
    )
}

/** How the player is laid out at a size. */
internal class PlayerMetrics(val side: Dp, val titleGap: Dp, val titleLines: Int, val glass: GlassSizes) {

    /**
     * Whether the line of lyrics has room above the glass without anything having to scroll, given
     * the [room] below the rod's times. Short screens never have it; More opens the lyrics there.
     */
    fun fitsLyricLine(room: Dp, fontScale: Float): Boolean {
        val title = TitleLine * titleLines * fontScale + ControlSize.Touch
        return glass.height >= FullGlass && room >= titleGap - LineLift + title + ControlSize.Touch + LineGap + glass.height + GlassLift
    }
}

/**
 * The cover's side is the screen's width or 46% of its height, whichever is smaller (38% with text
 * over 1.3×, when the title may take two lines). Short screens move the title up and shrink Play;
 * narrow ones shrink Play and the skips.
 */
internal fun playerMetrics(width: Dp, height: Dp, fontScale: Float): PlayerMetrics {
    val large = fontScale > LARGE_TEXT
    val short = height < ShortScreen
    val narrow = width < NarrowScreen
    return PlayerMetrics(
        side = min(width, height * if (large) LARGE_COVER else COVER),
        titleGap = if (short) TitleGap - ShortLift else TitleGap,
        titleLines = if (large) 2 else 1,
        glass = GlassSizes(
            height = if (short) 168.dp else FullGlass,
            play = if (short || narrow) 64.dp else ControlSize.Play,
            skip = if (narrow) ControlSize.Touch else ControlSize.Skip,
        ),
    )
}

/** From the waterline to the end of the times under the rod. */
private val RodBlock = 40.dp

/** The title stands 70 below the waterline: the rest of that after the times. */
private val TitleGap = 30.dp
private val ShortLift = 24.dp
private val GlassLift = 20.dp
private val FullGlass = 196.dp

/** With the line of lyrics the title moves this much closer to the rod. */
private val LineLift = 12.dp
private val LineGap = 4.dp
private val TitleLine = 31.dp
private val ShortScreen = 640.dp
private val NarrowScreen = 340.dp
private const val COVER = 0.46f
private const val LARGE_COVER = 0.38f
private const val LARGE_TEXT = 1.3f
private const val REVEAL_FROM = 0.78f
