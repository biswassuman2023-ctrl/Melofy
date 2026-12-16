package com.opentune.app.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.feature.player.MiniPlayer
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space

/**
 * The glass panel at the bottom: the current song, if there is one, and the tabs below it. The song
 * opens the player ([DockActions.onOpen], or a finger pulling it up through [openGesture]).
 * In a window wider than it is tall it is [compact]: a lower song row with the same buttons, and
 * less glass under it, so the screen behind keeps more of its height.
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
) {
    val effects = OpenTuneTheme.effects
    GlassSurface(GlassKind.FROST, RoundedCornerShape(Corner.Dock), modifier.fillMaxWidth()) {
        val below = when {
            hasTabs -> Space.XSmall
            compact -> CompactBottom
            else -> Space.Medium
        }
        Column(Modifier.padding(bottom = below)) {
            AnimatedContent(
                targetState = player,
                transitionSpec = { growing(effects) },
                contentAlignment = Alignment.BottomCenter,
                contentKey = { it.song != null },
                label = "dock song",
            ) { shown ->
                if (shown.song != null) {
                    MiniPlayer(
                        player = shown,
                        progress = progress,
                        onTogglePlay = actions.onTogglePlay,
                        onNext = actions.onNext,
                        onOpen = actions.onOpen,
                        openGesture = openGesture,
                        coverHidden = coverHidden,
                        onCoverPlaced = onCoverPlaced,
                        compact = compact,
                    )
                } else {
                    Spacer(Modifier.fillMaxWidth().height(Space.XSmall))
                }
            }
            if (hasTabs) DockTabs(tab, actions.onTab)
        }
    }
}

/** The first song making room for itself, or the last one giving it up. */
private fun AnimatedContentTransitionScope<*>.growing(effects: EffectsPolicy): ContentTransform =
    if (effects.lessMotion) {
        EnterTransition.None togetherWith ExitTransition.None using null
    } else {
        fadeIn(tween(Motion.DOCK_SONG)) togetherWith fadeOut(tween(Motion.DOCK_SONG)) using
            SizeTransform { _, _ -> tween(Motion.DOCK_SONG) }
    }

/** Under the rod of the compact dock: the glass's rounded ends still clear it. */
private val CompactBottom = 4.dp
