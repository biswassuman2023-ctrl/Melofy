package com.opentune.app.ui.feature.lyrics

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.playback.controller.PlaybackMoment
import com.opentune.app.ui.feature.nowplaying.GlassSizes
import com.opentune.app.ui.feature.nowplaying.NowPlayingActions
import com.opentune.app.ui.feature.nowplaying.SeekRod
import com.opentune.app.ui.feature.nowplaying.TransportGlass
import com.opentune.app.ui.feature.player.PlayerActivity
import com.opentune.app.ui.feature.player.PlayerProgress
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.light.AmbientBackground
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.rememberAmbientLight
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Space
import kotlin.time.Duration

/** What the lyrics ask of the app, besides what the player's own controls do. */
@Immutable
class LyricsActions(
    /** Playback's clock at this very moment; asked for every frame. */
    val moment: () -> PlaybackMoment,
    val onRetry: () -> Unit,
    /** Moves the words later by this much (negative: sooner); zero puts them back. */
    val onShift: (Duration) -> Unit,
)

/**
 * The song's words over the player, on the cover's own light: the song at the top, its words, the
 * rod and a small glass to play with. Turned on its side, the words stand beside the rest. It stays
 * open when the next song comes.
 */
@Composable
internal fun LyricsSheet(
    lyrics: LyricsUiState,
    actions: LyricsActions,
    player: PlayerUiState,
    progress: () -> PlayerProgress,
    light: CoverLight?,
    controls: NowPlayingActions,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onControlsPlaced: (Float?) -> Unit = {},
) {
    val song = player.song ?: return
    val paneName = stringResource(R.string.lyrics_pane)
    val playing = player.activity == PlayerActivity.PLAYING
    // The words of the last song are never shown over the next one's.
    val stage = if (lyrics.songId == song.id) lyrics.stage else LyricsStage.Loading
    val canTime = (stage as? LyricsStage.Ready)?.timeline?.isTimed == true
    val time = rememberLyricTime(lyrics, actions.moment, progress, playing, everyFrame = true)
    var timing by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    AmbientBackground(
        light = rememberAmbientLight(light),
        modifier = modifier
            .fillMaxSize()
            .semantics { paneTitle = paneName }
            .then(if (playing && stage is LyricsStage.Ready) Modifier.keepScreenOn() else Modifier),
    ) {
        Framed(
            head = {
                LyricsHead(song, onClose, timingOpen = timing, onTiming = if (canTime) ({ timing = !timing }) else null)
                if (timing && canTime) TimingRow(lyrics.offset, actions.onShift)
            },
            words = {
                if (stage is LyricsStage.Ready) {
                    LyricsList(stage, time, playing, { start -> controls.onSeek((start + lyrics.offset).coerceAtLeast(Duration.ZERO)) })
                } else {
                    LyricsNotice(stage, actions.onRetry)
                }
            },
            foot = { sizes, lift ->
                SeekRod(song.id, progress, controls.onSeek)
                TransportGlass(
                    player = player,
                    actions = controls,
                    sizes = sizes,
                    modifier = Modifier
                        .padding(start = Space.GlassEdge, end = Space.GlassEdge, top = Space.Medium, bottom = lift)
                        .reportsTop(onControlsPlaced),
                    modes = false,
                )
            },
        )
    }
}

/** Portrait: one above the other. Landscape: the song and its controls at the start, the words beside them. */
@Composable
private fun Framed(head: @Composable () -> Unit, words: @Composable () -> Unit, foot: @Composable (GlassSizes, lift: Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val inside = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
        val width = maxWidth
        if (width <= maxHeight) {
            Column(inside) {
                head()
                Box(Modifier.weight(1f).padding(top = AboveWords)) { words() }
                foot(sizesFor(width, PortraitGlass), FootLift)
            }
        } else {
            Row(inside) {
                Column(Modifier.weight(SONG_SHARE).fillMaxHeight()) {
                    // On a low screen the open timing row scrolls rather than squeezing the glass.
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { head() }
                    foot(sizesFor(width * SONG_SHARE, LandscapeGlass), LandscapeFootLift)
                }
                Box(Modifier.weight(1f - SONG_SHARE).fillMaxHeight()) { words() }
            }
        }
    }
}

private fun sizesFor(width: Dp, height: Dp) =
    GlassSizes(height = height, play = 64.dp, skip = if (width < NarrowGlass) ControlSize.Touch else ControlSize.Skip)

private val PortraitGlass = 92.dp
private val LandscapeGlass = 76.dp
private val NarrowGlass = 300.dp
private val FootLift = 20.dp
private val LandscapeFootLift = 8.dp

/** A line half scrolled away still takes touches a little above itself; this keeps it off the buttons there. */
private val AboveWords = 16.dp
private const val SONG_SHARE = 0.42f
