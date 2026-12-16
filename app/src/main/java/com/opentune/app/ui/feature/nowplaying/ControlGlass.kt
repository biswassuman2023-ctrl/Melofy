package com.opentune.app.ui.feature.nowplaying

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.playback.output.OutputDevice
import com.opentune.app.playback.output.OutputKind
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.feature.player.PlayerActivity
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.feature.player.UpNext
import com.opentune.app.ui.feature.player.isLasting
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** The sizes of the glass and its buttons; smaller on short and narrow screens. */
internal class GlassSizes(val height: Dp, val play: Dp, val skip: Dp)

/**
 * The player's control glass: one row of shuffle, previous, Play, next and repeat, and below it
 * where the sound plays and what follows. [output] is null where Android offers no picker: the
 * next song then takes the whole row.
 */
@Composable
internal fun ControlGlass(
    player: PlayerUiState,
    output: OutputDevice?,
    actions: NowPlayingActions,
    sizes: GlassSizes,
    modifier: Modifier = Modifier,
    onQueue: (() -> Unit)? = null,
) {
    GlassSurface(GlassKind.FROST, RoundedCornerShape(Corner.Panel), modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(PanelPadding)) {
            Transport(player, actions, sizes, Modifier.height(sizes.height - PillHeight - PanelPadding * 2))
            WhereItGoes(player, output, actions, onQueue)
        }
    }
}

/**
 * The landscape player's glass: the playing row alone, beside the cover. Where the sound plays and
 * what follows go below the waterline there ([WhereItGoes]).
 */
@Composable
internal fun TransportGlass(player: PlayerUiState, actions: NowPlayingActions, sizes: GlassSizes, modifier: Modifier = Modifier) {
    GlassSurface(GlassKind.FROST, RoundedCornerShape(Corner.Panel), modifier.fillMaxWidth()) {
        Transport(player, actions, sizes, Modifier.padding(horizontal = PanelPadding * 2).height(sizes.height))
    }
}

/** Where the sound plays and the next song, side by side; the next song takes the row without a picker. */
@Composable
internal fun WhereItGoes(
    player: PlayerUiState,
    output: OutputDevice?,
    actions: NowPlayingActions,
    onQueue: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Space.Small)) {
        output?.let { OutputPill(it, actions.onOutput, Modifier.weight(1f)) }
        player.upNext?.let { NextSong(it, onQueue, Modifier.weight(1f)) }
    }
}

@Composable
private fun Transport(player: PlayerUiState, actions: NowPlayingActions, sizes: GlassSizes, modifier: Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShuffleButton(player.shuffle, actions.onShuffle)
        RoundButton(
            icon = R.drawable.ic_skip_previous,
            label = stringResource(R.string.player_previous),
            onClick = actions.onPrevious,
            size = sizes.skip,
            iconSize = ControlSize.TransportIcon,
        )
        PlayDisc(player.activity, sizes.play, actions.onTogglePlay)
        RoundButton(
            icon = R.drawable.ic_skip_next,
            label = stringResource(R.string.player_next),
            onClick = actions.onNext,
            enabled = player.canSkipNext,
            size = sizes.skip,
            iconSize = ControlSize.TransportIcon,
        )
        RepeatButton(player.repeat, actions.onRepeat)
    }
}

/** Shuffle, with a dot under it when on; also in the queue's header. */
@Composable
internal fun ShuffleButton(on: Boolean, onClick: () -> Unit) = ModeButton(
    icon = R.drawable.ic_shuffle,
    label = stringResource(R.string.player_shuffle),
    state = stringResource(if (on) R.string.player_mode_on else R.string.player_mode_off),
    on = on,
    onClick = onClick,
)

/** Repeat: off, the queue, or this song (its own icon); also in the queue's header. */
@Composable
internal fun RepeatButton(repeat: RepeatMode, onClick: () -> Unit) = ModeButton(
    icon = if (repeat == RepeatMode.ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
    label = stringResource(R.string.player_repeat),
    state = stringResource(
        when (repeat) {
            RepeatMode.OFF -> R.string.player_mode_off
            RepeatMode.ALL -> R.string.player_repeat_queue
            RepeatMode.ONE -> R.string.player_repeat_song
        },
    ),
    on = repeat != RepeatMode.OFF,
    onClick = onClick,
)

/** Shuffle or repeat: a dot under it when on, and TalkBack says which. */
@Composable
private fun ModeButton(@DrawableRes icon: Int, label: String, state: String, on: Boolean, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Box(contentAlignment = Alignment.Center) {
        RoundButton(icon, label, onClick, Modifier.semantics { stateDescription = state })
        if (on) {
            Box(Modifier.offset(y = DotBelow).size(DotSize).background(colors.light, CircleShape))
        }
    }
}

/** Play or Pause: the one solid white thing on the screen, with a ring once a song takes a while to start. */
@Composable
private fun PlayDisc(activity: PlayerActivity, size: Dp, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    // The user has already asked to play while a song is being found, so the button offers Pause.
    val pauses = activity == PlayerActivity.PLAYING || activity == PlayerActivity.WAITING
    val finding = isLasting(activity == PlayerActivity.WAITING)
    Box(contentAlignment = Alignment.Center) {
        if (finding) {
            CircularProgressIndicator(
                modifier = Modifier.size(size + RingGap).clearAndSetSemantics { },
                color = colors.text,
                strokeWidth = 2.dp,
                trackColor = Color.Transparent,
            )
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(colors.action)
                .clickable(interactionSource = null, indication = DiscPress, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (pauses) R.drawable.ic_pause else R.drawable.ic_play),
                contentDescription = stringResource(if (pauses) R.string.player_pause else R.string.player_play),
                modifier = Modifier.size(ControlSize.TransportIcon),
                tint = colors.onAction,
            )
        }
    }
}

@Composable
private fun OutputPill(device: OutputDevice, onClick: () -> Unit, modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    val name = device.name ?: stringResource(
        when (device.kind) {
            OutputKind.PHONE -> R.string.output_phone
            OutputKind.HEADPHONES -> R.string.output_headphones
            OutputKind.BLUETOOTH -> R.string.output_bluetooth
            OutputKind.OTHER -> R.string.output_other
        },
    )
    val spoken = stringResource(R.string.output_button, name)
    Pill(
        modifier = modifier
            .clip(PillShape)
            .background(colors.text.copy(alpha = PILL_FILL))
            .clickable(interactionSource = null, indication = PillPress, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = spoken },
    ) {
        Icon(
            painterResource(if (device.kind == OutputKind.PHONE) R.drawable.ic_device_phone else R.drawable.ic_device_headphones),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        SongText(name, OpenTuneType.Chip, color = colors.text)
    }
}

/**
 * What plays after this song, and the way into the queue: pressed or pulled up, it opens it. Without
 * a queue to open (previews, tests of the player alone) it is only shown, with no fill, so it
 * doesn't look like a button.
 */
@Composable
private fun NextSong(next: UpNext, onQueue: (() -> Unit)?, modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    val openWords = stringResource(R.string.queue_open)
    val spoken = when (next) {
        is UpNext.Next -> stringResource(R.string.up_next_song, next.title)
        is UpNext.Shuffled -> pluralStringResource(R.plurals.up_next_shuffled_spoken, next.songs, next.songs)
        UpNext.LastSong -> stringResource(R.string.up_next_last)
    }
    val opens = if (onQueue == null) {
        Modifier.clearAndSetSemantics { contentDescription = spoken }
    } else {
        Modifier
            .clip(PillShape)
            .background(colors.text.copy(alpha = PILL_FILL))
            .opensByPullingUp(onQueue)
            .clickable(interactionSource = null, indication = PillPress, role = Role.Button, onClickLabel = openWords, onClick = onQueue)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick(openWords) { onQueue(); true }
            }
    }
    Pill(modifier.then(opens)) {
        when (next) {
            is UpNext.Next -> Artwork(next.coverUrl, next.artist ?: next.title, Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
            else -> Icon(painterResource(R.drawable.ic_queue), null, Modifier.size(20.dp), tint = colors.textSecondary)
        }
        Column {
            when (next) {
                is UpNext.Next -> {
                    SongText(stringResource(R.string.up_next), OpenTuneType.Label, color = colors.textSecondary)
                    SongText(next.title, OpenTuneType.Chip, color = colors.text)
                }
                is UpNext.Shuffled -> {
                    SongText(stringResource(R.string.up_next_shuffled), OpenTuneType.Label, color = colors.textSecondary)
                    SongText(pluralStringResource(R.plurals.up_next_songs, next.songs, next.songs), OpenTuneType.Chip, color = colors.text)
                }
                UpNext.LastSong -> SongText(stringResource(R.string.up_next_last), OpenTuneType.Chip, color = colors.textSecondary)
            }
        }
    }
}

/** Pulling the next song up opens the queue, as the specification's "tap or pull up for the queue" says. */
@Composable
private fun Modifier.opensByPullingUp(onQueue: () -> Unit): Modifier {
    val far = with(LocalDensity.current) { PullUp.toPx() }
    var pulled by remember { mutableFloatStateOf(0f) }
    return draggable(
        state = rememberDraggableState { pulled += it },
        orientation = Orientation.Vertical,
        onDragStarted = { pulled = 0f },
        onDragStopped = { speed -> if (pulled < -far || speed < -PULL_FLING) onQueue() },
    )
}

private val PullUp = 40.dp
private const val PULL_FLING = 800f

@Composable
private fun Pill(modifier: Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier = modifier.heightIn(min = PillHeight).padding(horizontal = Space.Medium),
    horizontalArrangement = Arrangement.spacedBy(Space.Small + 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
)

private val PanelPadding = 8.dp
private val PillHeight = 56.dp
private val PillShape = RoundedCornerShape(28.dp)
private val PillPress = PressIndication(PillShape, shrinks = true)
private val DiscPress = PressIndication(CircleShape, shrinks = true)
private val DotSize = 4.dp
private val DotBelow = 17.dp
private val RingGap = 10.dp
private const val PILL_FILL = 0.08f
