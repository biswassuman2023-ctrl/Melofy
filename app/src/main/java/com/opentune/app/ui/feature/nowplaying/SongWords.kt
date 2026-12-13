package com.opentune.app.ui.feature.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.toSize
import com.opentune.app.R
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.feature.player.PlayerActivity
import com.opentune.app.ui.feature.player.PlayerSong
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
    onMore: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OpenTuneTheme.colors
    val anchor = remember { MoreAnchor() }
    Column(modifier.padding(start = Space.ScreenEdge, end = Space.GlassEdge)) {
        SongText(song.title, OpenTuneType.Title, Modifier.padding(end = Space.Small), colors.text, maxLines = titleLines)
        Row(verticalAlignment = Alignment.CenterVertically) {
            when (activity) {
                // Said at once: the user has asked to play and should know why nothing is heard yet.
                PlayerActivity.WAITING -> SongText(stringResource(R.string.player_finding_song), OpenTuneType.PlayerArtist, Modifier.weight(1f), colors.textSecondary)
                PlayerActivity.STOPPED -> SongText(stringResource(R.string.player_press_play_to_retry), OpenTuneType.PlayerArtist, Modifier.weight(1f), colors.error)
                else -> SongText(song.artist.orEmpty(), OpenTuneType.PlayerArtist, Modifier.weight(1f), colors.textSecondary)
            }
            // §7.2: the Favourite star takes its place here, 8 before More, with Phase 5 favourites.
            // Nothing is drawn until it can really save; More keeps its place at the end of the line.
            Spacer(Modifier.width(Space.Small))
            RoundButton(
                icon = R.drawable.ic_more,
                label = stringResource(R.string.player_more),
                onClick = { onMore(anchor.bounds) },
                modifier = Modifier
                    .background(colors.text.copy(alpha = MORE_FILL), CircleShape)
                    .onGloballyPositioned { anchor.bounds = Rect(it.positionOnScreen(), it.size.toSize()) },
                size = ControlSize.Touch,
            )
        }
    }
}

private class MoreAnchor {
    var bounds: Rect? = null
}

private const val MORE_FILL = 0.08f
