package com.opentune.app.ui.feature.nowplaying

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.playback.output.OutputDevice
import com.opentune.app.playback.output.OutputKind
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.components.opensWhenPulledUp
import com.opentune.app.ui.feature.player.PlayerActivity
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.feature.player.UpNext
import com.opentune.app.ui.feature.player.isLasting
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import kotlin.math.roundToInt

/** The sizes of Previous, Play and Next: smaller beside the cover in landscape and on narrow screens. */
internal class TransportSizes(val play: Dp, val playTouch: Dp, val skip: Dp, val skipTouch: Dp) {
    companion object {
        val Full = TransportSizes(play = 56.dp, playTouch = 88.dp, skip = 56.dp, skipTouch = 64.dp)
        val Compact = TransportSizes(play = 46.dp, playTouch = 72.dp, skip = 46.dp, skipTouch = 56.dp)
    }
}

/**
 * Previous, Play and Next as glyphs on the background, not on a panel of their own; Play has the
 * cover's light behind it, and a ring once a song takes a while to start.
 */
@Composable
internal fun TransportRow(
    player: PlayerUiState,
    actions: NowPlayingActions,
    modifier: Modifier = Modifier,
    sizes: TransportSizes = TransportSizes.Full,
) {
    val colors = OpenTuneTheme.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
        RoundButton(
            icon = R.drawable.ic_transport_previous,
            label = stringResource(R.string.player_previous),
            onClick = actions.onPrevious,
            size = sizes.skipTouch,
            iconSize = sizes.skip,
            tint = colors.text,
        )
        PlayGlyph(player.activity, sizes, actions.onTogglePlay)
        RoundButton(
            icon = R.drawable.ic_transport_next,
            label = stringResource(R.string.player_next),
            onClick = actions.onNext,
            enabled = player.canSkipNext,
            size = sizes.skipTouch,
            iconSize = sizes.skip,
            tint = colors.text,
        )
    }
}

/** Play or Pause, with a soft glow of the cover's light behind it in the dark. */
@Composable
private fun PlayGlyph(activity: PlayerActivity, sizes: TransportSizes, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val effects = OpenTuneTheme.effects
    // The user has already asked to play while a song is being found, so the button offers Pause.
    val pauses = activity == PlayerActivity.PLAYING || activity == PlayerActivity.WAITING
    val finding = isLasting(activity == PlayerActivity.WAITING)
    val glows = colors.isDark && !effects.solidPanels
    val glow = colors.light
    // The glow is drawn behind the button, not in it, so the button's round clip doesn't cut it off.
    Box(
        modifier = if (glows) {
            Modifier.drawBehind {
                val reach = size.minDimension * GLOW_REACH
                drawCircle(Brush.radialGradient(colorStops = GlowStops(glow), center = center, radius = reach), radius = reach)
            }
        } else {
            Modifier
        },
        contentAlignment = Alignment.Center,
    ) {
        RoundButton(
            icon = if (pauses) R.drawable.ic_pause else R.drawable.ic_play,
            label = stringResource(if (pauses) R.string.player_pause else R.string.player_play),
            onClick = onClick,
            size = sizes.playTouch,
            iconSize = sizes.play,
            tint = colors.text,
        ) {
            if (finding) {
                CircularProgressIndicator(
                    modifier = Modifier.size(sizes.play + RingGap).clearAndSetSemantics { },
                    color = colors.text,
                    strokeWidth = 2.dp,
                    trackColor = Color.Transparent,
                )
            }
        }
    }
}

/** The cover's light, strongest at the middle and gone well before the glow's edge. */
@Suppress("FunctionName")
private fun GlowStops(light: Color) = arrayOf(
    0f to light.copy(alpha = GLOW),
    0.45f to light.copy(alpha = GLOW * 0.4f),
    1f to Color.Transparent,
)

/**
 * The phone's media volume between a quiet and a loud speaker. Dragging or tapping sets it at once;
 * the volume keys move it too. TalkBack can set it and step it.
 */
@Composable
internal fun VolumeRow(level: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    Row(modifier.fillMaxWidth().height(VolumeHeight), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_volume_low), null, Modifier.size(SpeakerSize), tint = colors.textSecondary)
        Spacer(Modifier.width(SpeakerGap))
        VolumeTrack(level, onChange, Modifier.weight(1f))
        Spacer(Modifier.width(SpeakerGap))
        Icon(painterResource(R.drawable.ic_volume_high), null, Modifier.size(SpeakerSize), tint = colors.textSecondary)
    }
}

@Composable
private fun VolumeTrack(level: Float, onChange: (Float) -> Unit, modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    val change by rememberUpdatedState(onChange)
    var dragged by remember { mutableStateOf<Float?>(null) }
    val shown = (dragged ?: level).coerceIn(0f, 1f)
    val thick by animateDpAsState(if (dragged != null && !OpenTuneTheme.effects.lessMotion) TrackActive else TrackIdle, label = "volume")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val name = stringResource(R.string.player_volume)
    val state = stringResource(R.string.player_volume_level, (shown * 100).roundToInt())
    val quieter = stringResource(R.string.player_volume_down)
    val louder = stringResource(R.string.player_volume_up)
    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(rtl) {
                fun at(x: Float) = (x / size.width).coerceIn(0f, 1f).let { if (rtl) 1f - it else it }
                detectTapGestures { change(at(it.x)) }
            }
            .pointerInput(rtl) {
                fun at(x: Float) = (x / size.width).coerceIn(0f, 1f).let { if (rtl) 1f - it else it }
                detectHorizontalDragGestures(
                    onDragStart = { dragged = at(it.x) },
                    onDragEnd = { dragged = null },
                    onDragCancel = { dragged = null },
                ) { pointer, _ ->
                    pointer.consume()
                    dragged = at(pointer.position.x)
                    change(at(pointer.position.x))
                }
            }
            .semantics {
                contentDescription = name
                stateDescription = state
                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                setProgress { change(it.coerceIn(0f, 1f)); true }
                customActions = listOf(
                    CustomAccessibilityAction(quieter) { change((level - STEP).coerceAtLeast(0f)); true },
                    CustomAccessibilityAction(louder) { change((level + STEP).coerceAtMost(1f)); true },
                )
            }
            .drawBehind {
                val height = thick.toPx()
                val top = (size.height - height) / 2f
                val radius = CornerRadius(height / 2f)
                drawRoundRect(colors.text.copy(alpha = TRACK_ALPHA), Offset(0f, top), Size(size.width, height), radius)
                val filled = size.width * shown
                val left = if (rtl) size.width - filled else 0f
                drawRoundRect(colors.light, Offset(left, top), Size(filled, height), radius)
            },
    )
}

/**
 * The foot of the player: Lyrics, where the sound plays, and the queue, always in that order and
 * place. A button with nothing behind it isn't there, but leaves its place empty. While the queue
 * is open, shuffle and repeat ([modes]) take the middle.
 */
@Composable
internal fun PlayerActionRow(
    lyrics: (() -> Unit)?,
    output: OutputDevice?,
    onOutput: () -> Unit,
    queue: (() -> Unit)?,
    queueOpen: Boolean,
    upNext: UpNext?,
    modifier: Modifier = Modifier,
    modes: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            lyrics?.let { RowButton(R.drawable.ic_lyrics, stringResource(R.string.player_lyrics), it, clickLabel = stringResource(R.string.lyrics_open)) }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            when {
                modes != null -> modes()
                output != null -> RowButton(
                    icon = R.drawable.ic_output,
                    label = stringResource(R.string.player_output),
                    onClick = onOutput,
                    spoken = stringResource(R.string.output_button, output.spokenName()),
                )
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            queue?.let {
                RowButton(
                    icon = R.drawable.ic_queue,
                    label = stringResource(R.string.queue_pane),
                    onClick = it,
                    active = queueOpen,
                    // As the next-song pill did, pulling the closed queue's button up opens it too.
                    modifier = if (queueOpen) Modifier else Modifier.opensWhenPulledUp(it),
                    state = if (queueOpen) stringResource(R.string.player_open_now) else upNext?.let { next -> upNextWords(next) },
                    clickLabel = stringResource(if (queueOpen) R.string.queue_close else R.string.queue_open),
                )
            }
        }
    }
}

/** What TalkBack hears of what plays next: "Next: Hollow". */
@Composable
private fun upNextWords(next: UpNext): String = when (next) {
    is UpNext.Next -> stringResource(R.string.up_next_song, next.title)
    is UpNext.Shuffled -> pluralStringResource(R.plurals.up_next_shuffled_spoken, next.songs, next.songs)
    UpNext.LastSong -> stringResource(R.string.up_next_last)
}

/** A glyph in the player's foot; an open one stands on a soft square. */
@Composable
private fun RowButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    state: String? = null,
    spoken: String? = null,
    clickLabel: String? = null,
) {
    val colors = OpenTuneTheme.colors
    Box(
        modifier = modifier
            .size(ControlSize.Touch)
            .clickable(interactionSource = null, indication = TilePress, role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken ?: label
                role = Role.Button
                state?.let { stateDescription = it }
                onClick(clickLabel) { onClick(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (active) Box(Modifier.size(TileSize).background(colors.text.copy(alpha = TILE_FILL), TileShape))
        Icon(painterResource(icon), null, Modifier.size(RowIcon), tint = if (active) colors.text else colors.textSecondary)
    }
}

/** Shuffle and repeat side by side in one capsule, while the queue is open. */
@Composable
internal fun ModesPill(shuffle: Boolean, repeat: RepeatMode, onShuffle: () -> Unit, onRepeat: () -> Unit) {
    val colors = OpenTuneTheme.colors
    // The capsule is drawn shorter than its 48 touch targets, as the reference's is.
    val fill = colors.text.copy(alpha = PILL_FILL)
    Row(
        Modifier.drawBehind {
            val inset = PillInset.toPx()
            drawRoundRect(fill, Offset(0f, inset), Size(size.width, size.height - inset * 2), CornerRadius((size.height - inset * 2) / 2f))
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillSegment(
            icon = R.drawable.ic_shuffle,
            label = stringResource(R.string.player_shuffle),
            state = stringResource(if (shuffle) R.string.player_mode_on else R.string.player_mode_off),
            on = shuffle,
            onClick = onShuffle,
        )
        Box(Modifier.width(1.dp).height(PillDivider).background(colors.text.copy(alpha = DIVIDER_ALPHA)))
        PillSegment(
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
            onClick = onRepeat,
        )
    }
}

@Composable
private fun PillSegment(@DrawableRes icon: Int, label: String, state: String, on: Boolean, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Box(
        modifier = Modifier
            .size(SegmentWidth, ControlSize.Touch)
            .then(
                if (on) {
                    val lit = colors.text.copy(alpha = SEGMENT_ON)
                    Modifier.drawBehind {
                        val inset = (PillInset * 2).toPx()
                        val height = size.height - inset * 2
                        drawRoundRect(lit, Offset(PillInset.toPx(), inset), Size(size.width - PillInset.toPx() * 2, height), CornerRadius(height / 2f))
                    }
                } else {
                    Modifier
                },
            )
            .clickable(interactionSource = null, indication = SegmentPress, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(RowIcon), tint = if (on) colors.text else colors.textSecondary)
    }
}

/** The device the sound plays on, under the foot. TalkBack hears it from the output button. */
@Composable
internal fun DeviceCaption(output: OutputDevice, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    Box(modifier.fillMaxWidth().clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        SongText(output.spokenName(), OpenTuneType.PlayerSmall, color = colors.textSecondary)
    }
}

@Composable
internal fun OutputDevice.spokenName(): String = name ?: stringResource(
    when (kind) {
        OutputKind.PHONE -> R.string.output_phone
        OutputKind.HEADPHONES -> R.string.output_headphones
        OutputKind.BLUETOOTH -> R.string.output_bluetooth
        OutputKind.OTHER -> R.string.output_other
    },
)

private val RingGap = 14.dp
private val VolumeHeight = 32.dp
private val SpeakerSize = 16.dp
private val SpeakerGap = 10.dp
private val TrackIdle = 5.dp
private val TrackActive = 9.dp
private val RowIcon = 22.dp
private val TileSize = 36.dp
private val TileShape = RoundedCornerShape(9.dp)
private val TilePress = PressIndication(TileShape, shrinks = true)
private val PillInset = 4.dp
private val SegmentPress = PressIndication(RoundedCornerShape(20.dp), shrinks = false)
private val SegmentWidth = 56.dp
private val PillDivider = 22.dp
private const val GLOW = 0.26f

/** How far the glow reaches, as a share of Play's touch target. */
private const val GLOW_REACH = 0.85f
private const val STEP = 0.07f
private const val TRACK_ALPHA = 0.22f
private const val TILE_FILL = 0.16f
private const val PILL_FILL = 0.10f
private const val SEGMENT_ON = 0.14f
private const val DIVIDER_ALPHA = 0.16f
