package com.opentune.app.ui.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.SongId
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.glass.ThinRod
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space
import kotlinx.coroutines.delay

/**
 * The current song in the dock. Pressing it opens the player ([onOpen]); [openGesture] lets a finger
 * pull it open. While the player is on screen its cover is the dock's grown up, so the dock's own
 * is hidden ([coverHidden]); [onCoverPlaced] tells where it lies, in root coordinates.
 * [compact] is the landscape dock's: a lower row and a smaller cover, the same buttons.
 */
@Composable
fun MiniPlayer(
    player: PlayerUiState,
    progress: () -> Float,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
    openGesture: Modifier = Modifier,
    coverHidden: Boolean = false,
    onCoverPlaced: (Rect) -> Unit = {},
    compact: Boolean = false,
    /** In a capsule of its own: a little lower, with its line inside the capsule's lower edge. */
    capsule: Boolean = false,
) {
    val song = player.song ?: return
    val searching = isLasting(player.activity == PlayerActivity.WAITING)
    val openLabel = stringResource(R.string.player_open)
    Column(modifier) {
        Row(
            modifier = Modifier
                .heightIn(min = if (compact) CompactRowHeight else if (capsule) CapsuleRowHeight else RowHeight)
                .padding(start = if (capsule) 12.dp else 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val opens = if (onOpen == null) {
                Modifier
            } else {
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .then(openGesture)
                    .clickable(interactionSource = null, indication = SongPress, onClickLabel = openLabel, role = Role.Button, onClick = onOpen)
            }
            val cover = if (compact) CompactCoverSize else CoverSize
            SongSummary(song, player.activity, searching, coverHidden, onCoverPlaced, cover, Modifier.weight(1f).then(opens))
            PlayButton(player.activity, searching, onTogglePlay)
            RoundButton(R.drawable.ic_skip_next, stringResource(R.string.player_next), onNext, enabled = player.canSkipNext)
        }
        ThinRod(progress, Modifier.padding(horizontal = if (capsule) CapsuleRodInset else Space.ScreenEdge).padding(bottom = if (capsule) CapsuleRodBelow else 0.dp))
    }
}

/** True once [happening] has been true for a while, so that what passes quickly doesn't flicker. */
@Composable
internal fun isLasting(happening: Boolean): Boolean {
    var lasting by remember(happening) { mutableStateOf(false) }
    LaunchedEffect(happening) {
        delay(Motion.DOCK_WAIT.toLong())
        lasting = true
    }
    return happening && lasting
}

@Composable
private fun SongSummary(
    song: PlayerSong,
    activity: PlayerActivity,
    searching: Boolean,
    coverHidden: Boolean,
    onCoverPlaced: (Rect) -> Unit,
    coverSize: Dp,
    modifier: Modifier,
) {
    val effects = OpenTuneTheme.effects
    val spoken = spokenSummary(song, activity)
    AnimatedContent(
        targetState = song,
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        transitionSpec = {
            fadeIn(Motion.fade(Motion.DOCK_SONG, effects)) togetherWith
                fadeOut(Motion.fade(Motion.DOCK_SONG, effects)) using null
        },
        contentAlignment = Alignment.CenterStart,
        contentKey = { it.id },
        label = "song",
    ) { shown ->
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(
                shown.coverUrl,
                shown.artist ?: shown.title,
                Modifier
                    .size(coverSize)
                    .onGloballyPositioned { onCoverPlaced(it.boundsInRoot()) }
                    .alpha(if (coverHidden) 0f else 1f)
                    .clip(RoundedCornerShape(13.dp)),
            )
            Column {
                SongText(shown.title, OpenTuneType.Song, color = OpenTuneTheme.colors.text)
                // What the player is doing concerns the current song, not the one fading out.
                val status = if (shown.id == song.id) visibleStatus(activity, searching) else null
                (status ?: shown.artist)?.let { SongText(it, OpenTuneType.Artist, color = OpenTuneTheme.colors.textSecondary) }
            }
        }
    }
}

@Composable
private fun visibleStatus(activity: PlayerActivity, searching: Boolean): String? = when {
    searching -> stringResource(R.string.player_finding_song)
    activity == PlayerActivity.STOPPED -> stringResource(R.string.player_press_play_to_retry)
    else -> null
}

@Composable
private fun spokenSummary(song: PlayerSong, activity: PlayerActivity): String {
    val state = stringResource(
        when (activity) {
            PlayerActivity.PAUSED -> R.string.player_state_paused
            PlayerActivity.PLAYING -> R.string.player_state_playing
            PlayerActivity.WAITING -> R.string.player_state_finding
            PlayerActivity.STOPPED -> R.string.player_state_stopped
        },
    )
    return if (song.artist == null) {
        stringResource(R.string.dock_song_without_artist, song.title, state)
    } else {
        stringResource(R.string.dock_song, song.title, song.artist, state)
    }
}

@Composable
private fun PlayButton(activity: PlayerActivity, searching: Boolean, onClick: () -> Unit) {
    val pauses = activity == PlayerActivity.PLAYING || activity == PlayerActivity.WAITING
    RoundButton(
        icon = if (pauses) R.drawable.ic_pause else R.drawable.ic_play,
        label = stringResource(if (pauses) R.string.player_pause else R.string.player_play),
        onClick = onClick,
        iconSize = if (searching) SmallIcon else PlayIcon,
        behindIcon = {
            if (searching) {
                CircularProgressIndicator(
                    modifier = Modifier.size(SpinnerSize).clearAndSetSemantics { },
                    color = OpenTuneTheme.colors.text,
                    strokeWidth = 2.dp,
                    trackColor = Color.Transparent,
                )
            }
        },
    )
}

private val RowHeight = 66.dp
private val CapsuleRowHeight = 52.dp

/** The rod keeps clear of the capsule's round ends. */
private val CapsuleRodInset = 28.dp
private val CapsuleRodBelow = 4.dp
private val CoverSize = 44.dp

/** The landscape dock's: low enough to leave the screen room, high enough for 48 dp buttons. */
private val CompactRowHeight = 52.dp
private val CompactCoverSize = 40.dp
private val SongPress = PressIndication(RoundedCornerShape(16.dp), shrinks = false)
private val PlayIcon = 26.dp
private val SmallIcon = 18.dp
private val SpinnerSize = 36.dp

@Preview
@Composable
private fun MiniPlayerPreview() = OpenTuneTheme {
    val song = PlayerSong(SongId("preview"), "Night Bus Home", "Low Signal", coverUrl = null)
    MiniPlayer(PlayerUiState(song, PlayerActivity.STOPPED), { 0.4f }, {}, {})
}
