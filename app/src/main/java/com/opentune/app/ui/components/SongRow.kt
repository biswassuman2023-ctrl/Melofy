package com.opentune.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.playback.sound.PlayingFormat
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText

/**
 * One song in a list: its cover, name and artist, its length, pressed to play it, and its menu at
 * the end. It is never glass: rows lie on the light, and only the cover carries a fine edge, so a
 * pale or grey cover keeps its shape. TalkBack hears the song as one thing, with the menu as an
 * action too, and [rowActions] beside it. [handle], for lists whose songs can be moved, comes before
 * the menu.
 */
@Composable
fun SongRow(
    title: String,
    artist: String?,
    coverUrl: String?,
    onPlay: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    length: String? = null,
    rowActions: List<SongAction> = emptyList(),
    handle: (@Composable () -> Unit)? = null,
    /** What is really heard, when this is the song that is loaded: lossless sound is marked. */
    format: PlayingFormat? = null,
    /** Whether the song is from the user's own server, which is said after the artist. */
    fromOwnServer: Boolean = false,
    /** Below the words, such as how far a download has come. */
    under: (@Composable () -> Unit)? = null,
) {
    val colors = OpenTuneTheme.colors
    val more = stringResource(R.string.search_more_for, title)
    Row(modifier.heightIn(min = ControlSize.Row), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = ControlSize.Row)
                .clip(RowShape)
                .clickable(
                    interactionSource = null,
                    indication = RowPress,
                    onClickLabel = stringResource(R.string.search_play),
                    role = Role.Button,
                    onClick = onPlay,
                )
                .semantics {
                    customActions = rowActions.map { CustomAccessibilityAction(it.label) { it.onClick(); true } } +
                        CustomAccessibilityAction(more) { onMore(); true }
                },
            horizontalArrangement = Arrangement.spacedBy(CoverGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(
                coverUrl,
                artist ?: title,
                Modifier.size(CoverSize).clip(CoverShape).border(CoverEdge, colors.hairline, CoverShape),
            )
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                SongText(title, OpenTuneType.Song, color = colors.text)
                SecondLine(artist, format, fromOwnServer)
                under?.invoke()
            }
            length?.let { Text(it, style = OpenTuneType.Label, color = colors.textSecondary, maxLines = 1) }
        }
        handle?.invoke()
        RoundButton(R.drawable.ic_more, more, onMore, iconSize = MoreIcon, tint = colors.textSecondary)
    }
}

/** The badge of lossless sound, the artist, and the user's own server; a long artist gives way to the others. */
@Composable
private fun SecondLine(artist: String?, format: PlayingFormat?, fromOwnServer: Boolean) {
    val colors = OpenTuneTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        FormatBadge(format)
        artist?.let { SongText(it, OpenTuneType.Artist, Modifier.weight(1f, fill = false), colors.textSecondary) }
        if (fromOwnServer) Text(stringResource(R.string.song_on_own_server), style = OpenTuneType.Label, color = colors.textSecondary, maxLines = 1)
    }
}

private val CoverSize = 52.dp
private val CoverGap = 14.dp
private val CoverEdge = 1.dp
private val CoverShape = RoundedCornerShape(Corner.Thumb)
private val MoreIcon = 22.dp
private val RowShape = RoundedCornerShape(14.dp)
private val RowPress = PressIndication(RowShape)

@Preview
@Composable
private fun SongRowPreview() = OpenTuneTheme {
    SongRow("Night Bus Home", "Low Signal", coverUrl = null, onPlay = {}, onMore = {}, length = "3:42")
}
