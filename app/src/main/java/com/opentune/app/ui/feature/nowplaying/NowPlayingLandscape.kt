package com.opentune.app.ui.feature.nowplaying

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import com.opentune.app.playback.output.OutputDevice
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.feature.player.PlayerProgress
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverWithWaterline
import com.opentune.app.ui.light.rememberAmbientLight
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space

/**
 * The player turned on its side, as the specification draws it: the cover stands at the start edge
 * on the waterline, the song's name and the playing glass beside it above the line, the rod along
 * the line across the whole width, and where the sound plays and what follows below it.
 */
@Composable
internal fun LandscapePlayer(
    player: PlayerUiState,
    progress: () -> PlayerProgress,
    light: CoverLight?,
    output: OutputDevice?,
    actions: NowPlayingActions,
    sheet: PlayerSheetState,
    reveal: () -> Float,
    queueShown: Boolean,
    opensQueue: (() -> Unit)?,
    width: Dp,
    height: Dp,
) {
    val song = player.song ?: return
    val density = LocalDensity.current
    val bottomBar = WindowInsets.navigationBars.asPaddingValues(density).calculateBottomPadding()
    val sides = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    val side = landscapeCoverSide(width, height, bottomBar)
    val effects = OpenTuneTheme.effects
    val pull = remember(sheet, effects) { PullToClose(sheet, effects) }
    var menuAt by remember { mutableStateOf<Rect?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    // Messages go to the foot of the screen: above the glass here would cover the song's name.
    LaunchedEffect(sheet) { sheet.controlsTop = null }
    CoverWithWaterline(
        light = rememberAmbientLight(light),
        coverSize = side,
        cover = { Artwork(song.coverUrl, song.artist ?: song.title, Modifier.fillMaxSize()) },
        modifier = Modifier
            .fillMaxSize()
            .closesByDragging(sheet)
            .semantics { isTraversalGroup = true }
            .then(if (queueShown) Modifier.clearAndSetSemantics { } else Modifier),
        topShade = { sheet.progress },
        coverAlignment = Alignment.TopStart,
    ) {
        CloseLens(
            actions.onClose,
            Modifier
                .windowInsetsPadding(WindowInsets.statusBars.union(sides))
                .padding(Space.GlassEdge, Space.Small)
                .graphicsLayer { alpha = reveal() }
                .semantics { traversalIndex = 0f },
        )
        BesideTheCover(player, actions, pull, side, reveal, Modifier.windowInsetsPadding(sides.only(WindowInsetsSides.End))) { at ->
            menuAt = at
            menuOpen = true
        }
        SeekRod(
            songId = song.id,
            progress = progress,
            onSeek = actions.onSeek,
            modifier = Modifier
                .windowInsetsPadding(sides)
                .padding(top = side - ControlSize.Touch / 2)
                .graphicsLayer { alpha = reveal() }
                .semantics { traversalIndex = 2f },
        )
        WhereItGoes(
            player = player,
            output = output,
            actions = actions,
            onQueue = opensQueue,
            modifier = Modifier
                .windowInsetsPadding(sides)
                .padding(start = side + Space.Medium, end = TimeRoom, top = side + ControlSize.Touch / 2 + Space.XSmall)
                .startsNoClose(pull)
                .graphicsLayer { alpha = reveal() }
                .semantics { traversalIndex = 4f },
        )
    }
    if (menuOpen) {
        PlayerMore(song = song, anchor = menuAt, actions = actions, onDismiss = { menuOpen = false })
    }
}

/** The song's name and the playing glass, between the status bar and the rod; they scroll when they don't fit. */
@Composable
private fun BesideTheCover(
    player: PlayerUiState,
    actions: NowPlayingActions,
    pull: PullToClose,
    side: Dp,
    reveal: () -> Float,
    modifier: Modifier,
    onMore: (Rect?) -> Unit,
) {
    val song = player.song ?: return
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val room = side - ControlSize.Touch / 2 - status
    Box(
        modifier
            .padding(start = side + Space.Small, top = status)
            .heightIn(max = room),
    ) {
        Column(
            modifier = Modifier
                .nestedScroll(pull)
                .verticalScroll(rememberScrollState())
                .graphicsLayer { alpha = reveal() },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = room),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                SongWords(
                    song = song,
                    activity = player.activity,
                    titleLines = 1,
                    saving = actions.saving,
                    onMore = onMore,
                    modifier = Modifier.padding(top = Space.Medium).semantics { traversalIndex = 1f },
                )
                TransportGlass(
                    player = player,
                    actions = actions,
                    sizes = LandscapeGlass,
                    modifier = Modifier
                        .padding(start = Space.Medium, end = Space.GlassEdge, top = Space.Medium, bottom = Space.Small)
                        .startsNoClose(pull)
                        .semantics { traversalIndex = 3f },
                )
            }
        }
    }
}

/**
 * The cover's side: 73% of the height, as specified, but never so tall that the rod and the row
 * below it lose their room, nor wider than 45% of the screen.
 */
internal fun landscapeCoverSide(width: Dp, height: Dp, bottomBar: Dp): Dp =
    max(MinCover, min(min(height * COVER_SHARE, height - bottomBar - BelowLine), width * MOST_WIDTH))

/** The playing row beside the cover: Play 64, the skips 56, in 76 of glass. */
private val LandscapeGlass = GlassSizes(height = 76.dp, play = 64.dp, skip = 56.dp)

/** Below the waterline: half the rod's touch, the row's 56 and a little air. */
private val BelowLine = 92.dp
private val MinCover = 160.dp

/** Room at the end of the row for the rod's end time. */
private val TimeRoom = 72.dp
private const val COVER_SHARE = 0.73f
private const val MOST_WIDTH = 0.45f
