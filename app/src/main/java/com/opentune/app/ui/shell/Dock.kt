package com.opentune.app.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.feature.player.MiniPlayer
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.glass.GlassGroup
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme

/**
 * What floats at the bottom: the current song in a capsule of its own, if there is one, and below
 * it the tabs in a second capsule with Search round beside them. The song opens the player
 * ([DockActions.onOpen], or a finger pulling it up through [openGesture]). Where the tabs are at the
 * side ([hasTabs] false) only the song is here. In a window wider than it is tall it is [compact]:
 * a lower song capsule with the same buttons. [lit]: the tabs take the playing cover's light.
 * The pieces share one blurred copy of what lies behind them ([GlassGroup]).
 */
@Composable
fun Dock(
    player: PlayerUiState,
    progress: () -> Float,
    tab: TopLevelDestination?,
    actions: DockActions,
    modifier: Modifier = Modifier,
    hasTabs: Boolean = true,
    openGesture: Modifier = Modifier,
    coverHidden: Boolean = false,
    onCoverPlaced: (Rect) -> Unit = {},
    compact: Boolean = false,
    lit: Boolean = false,
    searching: Boolean = false,
) {
    val effects = OpenTuneTheme.effects
    // The song that was last shown stays while its capsule closes, so it doesn't empty first.
    var shownPlayer by remember { mutableStateOf(player) }
    if (player.song != null) shownPlayer = player
    GlassGroup(modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PiecesGap)) {
            AnimatedVisibility(
                visible = player.song != null,
                enter = if (effects.lessMotion) EnterTransition.None else fadeIn(tween(Motion.DOCK_SONG)) + expandVertically(tween(Motion.DOCK_SONG)),
                exit = if (effects.lessMotion) ExitTransition.None else fadeOut(tween(Motion.DOCK_SONG)) + shrinkVertically(tween(Motion.DOCK_SONG)),
                label = "dock song",
            ) {
                GlassSurface(GlassKind.FROST, CapsuleShape, Modifier.fillMaxWidth().testTag(DOCK_SONG_TAG)) {
                    MiniPlayer(
                        player = shownPlayer,
                        progress = progress,
                        onTogglePlay = actions.onTogglePlay,
                        onNext = actions.onNext,
                        onOpen = actions.onOpen,
                        openGesture = openGesture,
                        coverHidden = coverHidden,
                        onCoverPlaced = onCoverPlaced,
                        compact = compact,
                        capsule = true,
                    )
                }
            }
            if (hasTabs) {
                Row(horizontalArrangement = Arrangement.spacedBy(PiecesGap), verticalAlignment = Alignment.CenterVertically) {
                    GlassSurface(GlassKind.FROST, CapsuleShape, Modifier.weight(1f).height(BarHeight)) {
                        DockTabs(tab, actions.onTab, lit, Modifier.padding(BarInset))
                    }
                    GlassSurface(GlassKind.FROST, CircleShape, Modifier.size(BarHeight), contentAlignment = Alignment.Center) {
                        SearchButton(searching, lit, actions.onSearch, Modifier.padding(BarInset))
                    }
                }
            }
        }
    }
}

/** For tests to find the song's capsule by. */
internal const val DOCK_SONG_TAG = "dock song"

internal val CapsuleShape = CircleShape

/** The tab bar and Search are this high; the chosen tab's light sits [BarInset] inside. */
internal val BarHeight = 64.dp
internal val BarInset = 4.dp

/** Between the song and the tabs, and between the tabs and Search. */
internal val PiecesGap = 8.dp
