package com.opentune.app.ui.feature.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.opentune.app.R
import com.opentune.app.playback.controller.PlaybackMoment
import com.opentune.app.playback.output.OutputDevice
import com.opentune.app.playback.sound.PlaybackSound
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
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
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
    /** Sets the phone's media volume; without it there is no volume row. */
    val onVolume: ((Float) -> Unit)? = null,
)

/**
 * The full player: the cover edge to edge across the top, fading into its own light; below it the
 * song, the line being sung, the seek bar, Previous, Play and Next, the volume, and Lyrics, where the
 * sound plays and the queue. The queue opens over the top part; the controls stay. The lyrics open
 * over everything.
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
    volume: Float? = null,
) {
    val song = player.song ?: return
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    val queueShown = queueOpen && queue?.current != null
    val lyricsShown = lyricsOpen && lyrics?.isOn == true
    val openLyrics = {
        queueOpen = false
        lyricsOpen = true
    }
    val ready = lyrics?.takeIf { it.songId == song.id }?.stage as? LyricsStage.Ready
    val ways = PlayerWays(
        covered = lyricsShown,
        queueOpen = queueShown,
        onQueue = if (queue != null && queueActions != null) ({ queueOpen = !queueOpen }) else null,
        onLyrics = if (lyrics?.isOn == true && lyricsActions != null) openLyrics else null,
        line = if (ready != null && lyricsActions != null) LyricLineSource(lyrics, ready, lyricsActions, openLyrics) else null,
        volume = volume?.takeIf { actions.onVolume != null },
        queuePanel = if (queue != null && queueActions != null) {
            { onMore, showsSong, panelModifier ->
                QueueSheet(queue, queueActions, { queueOpen = false }, panelModifier, showsSong) { QueueHeadEnd(player, actions, onMore) }
            }
        } else {
            null
        },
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
        val parts = PlayerParts(player, progress, light, output, actions, sheet, reveal, ways, lyricsActions?.moment)
        if (maxWidth > maxHeight) {
            LandscapePlayer(parts, maxWidth, maxHeight)
        } else {
            PortraitPlayer(parts, maxWidth, maxHeight)
        }
        if (lyrics != null && lyricsActions != null) {
            OverThePlayer(lyricsShown) {
                LyricsSheet(lyrics, lyricsActions, player, progress, light, actions, { lyricsOpen = false }) { sheet.lyricsControlsTop = it }
            }
        }
    }
}

/** The star and More of the playing song, at the end of the queue's head. */
@Composable
private fun QueueHeadEnd(player: PlayerUiState, actions: NowPlayingActions, onMore: (Rect?) -> Unit) {
    val song = player.song ?: return
    StarAndMore(song, actions.saving, onMore)
}

/** Everything both layouts of the player are made of. */
@Immutable
internal class PlayerParts(
    val player: PlayerUiState,
    val progress: () -> PlayerProgress,
    val light: CoverLight?,
    val output: OutputDevice?,
    val actions: NowPlayingActions,
    val sheet: PlayerSheetState,
    val reveal: () -> Float,
    val ways: PlayerWays,
    /** Playback's own clock, for the dot on the track. */
    val moment: (() -> PlaybackMoment)? = null,
)

/** The portrait player: the cover across the top, the song under it, the controls at the foot. */
@Composable
private fun PortraitPlayer(parts: PlayerParts, width: Dp, height: Dp) {
    val song = parts.player.song ?: return
    val metrics = playerMetrics(width, height, LocalDensity.current.fontScale)
    val effects = OpenTuneTheme.effects
    val pull = remember(parts.sheet, effects) { PullToClose(parts.sheet, effects) }
    var menuAt by remember { mutableStateOf<Rect?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val onMore: (Rect?) -> Unit = { at ->
        menuAt = at
        menuOpen = true
    }
    val queueOpen = parts.ways.queueOpen
    val coverShown by animateFloatAsState(if (queueOpen) 0f else 1f, tween(Motion.SHEET_OPEN), label = "cover")
    CoverBackdrop(
        light = parts.light,
        coverUrl = song.coverUrl,
        name = song.artist ?: song.title,
        coverHeight = metrics.coverHeight,
        coverShown = { coverShown },
        topShade = { parts.sheet.progress },
        modifier = Modifier
            .fillMaxSize()
            .closesByDragging(parts.sheet)
            // Under the open lyrics the player is hidden from TalkBack.
            .then(if (parts.ways.covered) Modifier.clearAndSetSemantics { } else Modifier),
    ) {
        Column(Modifier.fillMaxSize().nestedScroll(pull).verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().heightIn(min = height)) {
                Box(Modifier.fillMaxWidth().weight(1f).heightIn(min = UpperLeast)) {
                    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).graphicsLayer { alpha = parts.reveal() }) {
                        PlayerTop(parts.actions.onClose, parts.player.playingFrom, overCover = coverShown > 0.5f, showsOrigin = !queueOpen)
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = coverShown }
                                    .then(if (queueOpen) Modifier.clearAndSetSemantics { } else Modifier),
                            ) {
                                Spacer(Modifier.weight(1f))
                                SongWords(
                                    song = song,
                                    activity = parts.player.activity,
                                    titleLines = metrics.titleLines,
                                    saving = parts.actions.saving,
                                    onMore = onMore,
                                    modifier = Modifier.padding(bottom = HeadGap),
                                )
                            }
                            parts.ways.queuePanel?.let { panel ->
                                OverThePlayer(queueOpen) { panel(onMore, true, Modifier.fillMaxSize()) }
                            }
                        }
                    }
                }
                PlayerFoot(
                    parts = parts,
                    sizes = metrics.transport,
                    pull = pull,
                    modifier = Modifier
                        .graphicsLayer { alpha = parts.reveal() }
                        .onGloballyPositioned { parts.sheet.controlsTop = it.boundsInRoot().top }
                        .windowInsetsPadding(WindowInsets.navigationBars),
                )
            }
        }
    }
    if (menuOpen) {
        PlayerMore(song = song, anchor = menuAt, actions = parts.actions, onDismiss = { menuOpen = false }, onLyrics = parts.ways.onLyrics)
    }
}

/**
 * The controls, from the line being sung to the device the sound plays on: the same in both
 * layouts, and still there with the queue open.
 */
@Composable
internal fun PlayerFoot(parts: PlayerParts, sizes: TransportSizes, pull: PullToClose, modifier: Modifier = Modifier) {
    val player = parts.player
    val song = player.song ?: return
    val ways = parts.ways
    Column(modifier.fillMaxWidth().startsNoClose(pull)) {
        // Room is kept for the line while lyrics are on, so the controls don't jump when it comes.
        if (ways.onLyrics != null) {
            Box(Modifier.fillMaxWidth().height(LineRoom).padding(horizontal = PlayerGutter - LineInset)) {
                ways.line?.let {
                    LyricLineButton(
                        state = it.state,
                        ready = it.ready,
                        actions = it.actions,
                        progress = parts.progress,
                        playing = player.activity == PlayerActivity.PLAYING,
                        onOpen = it.onOpen,
                    )
                }
            }
        }
        SeekRod(
            songId = song.id,
            progress = parts.progress,
            onSeek = parts.actions.onSeek,
            wavy = true,
            // Under the open lyrics nobody sees the dot.
            live = rememberLiveFraction(song.id, parts.progress, parts.moment, player.activity == PlayerActivity.PLAYING && !ways.covered),
        )
        Spacer(Modifier.height(TransportGap))
        TransportRow(player, parts.actions, Modifier.padding(horizontal = PlayerGutter - TransportInset), sizes)
        val onVolume = parts.actions.onVolume
        if (ways.volume != null && onVolume != null) {
            Spacer(Modifier.height(VolumeGap))
            VolumeRow(ways.volume, onVolume, Modifier.padding(horizontal = PlayerGutter))
        }
        Spacer(Modifier.height(RowGap))
        PlayerActionRow(
            lyrics = ways.onLyrics,
            output = parts.output,
            onOutput = parts.actions.onOutput,
            queue = ways.onQueue,
            queueOpen = ways.queueOpen,
            upNext = player.upNext,
            modifier = Modifier.padding(horizontal = PlayerGutter - RowInset),
            modes = if (ways.queueOpen) {
                { ModesPill(player.shuffle, player.repeat, parts.actions.onShuffle, parts.actions.onRepeat) }
            } else {
                null
            },
        )
        parts.output?.let { DeviceCaption(it, Modifier.padding(top = CaptionGap)) }
        Spacer(Modifier.height(BottomGap))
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

/** How the portrait player is laid out at a size. */
internal class PlayerMetrics(val coverHeight: Dp, val titleLines: Int, val transport: TransportSizes)

/**
 * The cover runs the full width, as tall as it is wide but at most half the height (40% with text
 * over 1.3×, when the title may take two lines). Short or narrow screens get smaller controls.
 */
internal fun playerMetrics(width: Dp, height: Dp, fontScale: Float): PlayerMetrics {
    val large = fontScale > LARGE_TEXT
    return PlayerMetrics(
        coverHeight = min(width, height * if (large) LARGE_COVER else COVER),
        titleLines = if (large) 2 else 1,
        transport = if (height < ShortScreen || width < NarrowScreen) TransportSizes.Compact else TransportSizes.Full,
    )
}

/** The least room for the top part: the handle, the song and a little of the cover. */
private val UpperLeast = 150.dp

/** Between the artist and the line being sung. */
private val HeadGap = 20.dp
private val LineRoom = 48.dp

/** The line's press shape reaches a little past the gutter. */
private val LineInset = 8.dp
private val TransportGap = 14.dp
private val VolumeGap = 12.dp
private val RowGap = 10.dp
private val CaptionGap = 2.dp
private val BottomGap = 12.dp

/** The skip buttons' glyphs sit inside their touch targets: this keeps the glyphs on the gutter's line. */
private val TransportInset = 4.dp

/** A 22 glyph in a 48 target: its edge lies this far inside. */
private val RowInset = 13.dp
private val ShortScreen = 700.dp
private val NarrowScreen = 340.dp
private const val COVER = 0.5f
private const val LARGE_COVER = 0.4f
private const val LARGE_TEXT = 1.3f
private const val REVEAL_FROM = 0.78f
