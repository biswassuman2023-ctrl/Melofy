package com.opentune.app.ui.feature.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.opentune.app.R
import com.opentune.app.ui.components.FormatBadge
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.components.SongSaving
import com.opentune.app.ui.components.playingFormatOf
import com.opentune.app.ui.components.rememberFavourite
import com.opentune.app.ui.feature.player.PlayerActivity
import com.opentune.app.ui.feature.player.PlayerSong
import com.opentune.app.ui.feature.player.details
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/**
 * The song's title, one line (two with large text), cut short rather than scrolled; below it the
 * artist, or what the player is doing, level with More. What you do to the song sits there.
 */
@Composable
internal fun SongWords(
    song: PlayerSong,
    activity: PlayerActivity,
    titleLines: Int,
    saving: SongSaving?,
    onMore: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OpenTuneTheme.colors
    Row(modifier.padding(start = PlayerGutter, end = PlayerGutter - DiscInset), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            SongText(song.title, OpenTuneType.PlayerTitle, color = colors.text, maxLines = titleLines)
            when (activity) {
                // Said at once: the user has asked to play and should know why nothing is heard yet.
                PlayerActivity.WAITING -> SongText(stringResource(R.string.player_finding_song), OpenTuneType.PlayerArtist, color = colors.textSecondary)
                PlayerActivity.STOPPED -> SongText(stringResource(R.string.player_press_play_to_retry), OpenTuneType.PlayerArtist, color = colors.error)
                else -> Row(horizontalArrangement = Arrangement.spacedBy(Space.Small), verticalAlignment = Alignment.CenterVertically) {
                    SongText(song.artist.orEmpty(), OpenTuneType.PlayerArtist, Modifier.weight(1f, fill = false), colors.textSecondary)
                    val format = playingFormatOf(song.id)
                    FormatBadge(format)
                    if (format?.origin?.onOwnServer == true) {
                        Text(stringResource(R.string.song_on_own_server), style = OpenTuneType.Label, color = colors.textSecondary, maxLines = 1)
                    }
                }
            }
        }
        Spacer(Modifier.width(Space.Small))
        StarAndMore(song, saving, onMore)
    }
}

/** The favourite star and More, as soft discs; the queue's head has them too. */
@Composable
internal fun StarAndMore(song: PlayerSong, saving: SongSaving?, onMore: (Rect?) -> Unit) {
    val colors = OpenTuneTheme.colors
    val anchor = remember { MoreAnchor() }
    if (saving != null) Star(saving.rememberFavourite(song.id)) { on -> saving.star(song.details(), on) }
    RoundButton(
        icon = R.drawable.ic_more,
        label = stringResource(R.string.player_more),
        onClick = { onMore(anchor.bounds) },
        modifier = Modifier.onGloballyPositioned { anchor.bounds = Rect(it.positionOnScreen(), it.size.toSize()) },
        size = ControlSize.Touch,
        iconSize = DiscIcon,
        tint = colors.text,
        behindIcon = { Disc() },
    )
}

/** The soft round behind the star and More, so they read as buttons without a panel of their own. */
@Composable
private fun Disc() {
    Box(Modifier.size(DiscSize).background(OpenTuneTheme.colors.text.copy(alpha = DISC_FILL), CircleShape))
}

/**
 * Whether the song is a favourite: outlined or filled, so its shape shows it and not colour alone.
 * Until that is known ([on] is null) its space stays empty, so it can't flicker from off to on.
 */
@Composable
private fun Star(on: Boolean?, onChange: (Boolean) -> Unit) {
    if (on == null) {
        Spacer(Modifier.size(ControlSize.Touch))
        return
    }
    val colors = OpenTuneTheme.colors
    val state = stringResource(if (on) R.string.player_mode_on else R.string.player_mode_off)
    RoundButton(
        icon = if (on) R.drawable.ic_star_filled else R.drawable.ic_star,
        label = stringResource(R.string.favourite),
        onClick = { onChange(!on) },
        modifier = Modifier.semantics {
            stateDescription = state
            liveRegion = LiveRegionMode.Polite
        },
        size = ControlSize.Touch,
        iconSize = DiscIcon,
        tint = colors.text,
        behindIcon = { Disc() },
    )
}

private class MoreAnchor {
    var bounds: Rect? = null
}

/** The player's side margin, from the reference's proportions. */
internal val PlayerGutter = 28.dp
private val DiscSize = 32.dp
private val DiscIcon = 18.dp

/** A 32 disc in a 48 touch target: its edge lies this far inside the target. */
private val DiscInset = 8.dp
private const val DISC_FILL = 0.14f
