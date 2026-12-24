package com.opentune.app.ui.feature.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme

/**
 * The player turned on its side: the cover at the start edge, as tall as the window, fading into
 * its light; beside it the song and every control, scrolling when they don't fit. The queue opens
 * over the cover, so the controls stay.
 */
@Composable
internal fun LandscapePlayer(parts: PlayerParts, width: Dp, height: Dp) {
    val song = parts.player.song ?: return
    val sides = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    val side = landscapeCoverSide(width, height)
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
    // Messages go to the foot of the screen: above the controls here they would cover the song.
    LaunchedEffect(parts.sheet) { parts.sheet.controlsTop = null }
    CoverBackdrop(
        light = parts.light,
        coverUrl = song.coverUrl,
        name = song.artist ?: song.title,
        coverHeight = side,
        coverWidth = side,
        fadesToEnd = true,
        shadesStatusBar = !OpenTuneTheme.colors.isDark,
        coverShown = { coverShown },
        topShade = { parts.sheet.progress },
        modifier = Modifier
            .fillMaxSize()
            .closesByDragging(parts.sheet)
            .then(if (parts.ways.covered) Modifier.clearAndSetSemantics { } else Modifier),
    ) {
        Row(Modifier.fillMaxSize().windowInsetsPadding(sides)) {
            Box(Modifier.width(side).fillMaxHeight()) {
                // The handle and where the songs came from lie over the top of the cover.
                Column(Modifier.windowInsetsPadding(WindowInsets.statusBars).graphicsLayer { alpha = parts.reveal() * coverShown }) {
                    PlayerTop(parts.actions.onClose, parts.player.playingFrom, overCover = true, showsOrigin = !queueOpen)
                }
                parts.ways.queuePanel?.let { panel ->
                    OverThePlayer(queueOpen) {
                        // The song stays beside the queue here, so the queue doesn't say it again.
                        panel(onMore, false, Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(top = Gap))
                    }
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .nestedScroll(pull)
                    .verticalScroll(rememberScrollState())
                    .graphicsLayer { alpha = parts.reveal() },
            ) {
                Column(Modifier.fillMaxWidth().heightIn(min = height).windowInsetsPadding(WindowInsets.statusBars)) {
                    Spacer(Modifier.weight(1f))
                    SongWords(
                        song = song,
                        activity = parts.player.activity,
                        titleLines = 1,
                        saving = parts.actions.saving,
                        onMore = onMore,
                        modifier = Modifier.padding(bottom = Gap),
                    )
                    PlayerFoot(
                        parts = parts,
                        sizes = TransportSizes.Compact,
                        pull = pull,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
                    )
                }
            }
        }
    }
    if (menuOpen) {
        PlayerMore(song = song, anchor = menuAt, actions = parts.actions, onDismiss = { menuOpen = false }, onLyrics = parts.ways.onLyrics)
    }
}

/** The cover's side: the window's height, but never more than 46% of its width. */
internal fun landscapeCoverSide(width: Dp, height: Dp): Dp = min(height, width * MOST_WIDTH)

private val Gap = 12.dp
private const val MOST_WIDTH = 0.46f
