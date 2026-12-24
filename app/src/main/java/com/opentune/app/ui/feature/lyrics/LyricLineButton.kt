package com.opentune.app.ui.feature.lyrics

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.opensWhenPulledUp
import com.opentune.app.ui.feature.player.PlayerProgress
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/**
 * The line being sung, above the player's control glass: the way into the lyrics, pressed or pulled
 * up. It reads "Lyrics" while nobody sings and when the words have no times.
 */
@Composable
internal fun LyricLineButton(
    state: LyricsUiState,
    ready: LyricsStage.Ready,
    actions: LyricsActions,
    progress: () -> PlayerProgress,
    playing: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OpenTuneTheme.colors
    val time = rememberLyricTime(state, actions.moment, progress, playing, everyFrame = false)
    val sung by remember(ready) { derivedStateOf { time()?.let(ready.timeline::lineAt)?.text } }
    val name = stringResource(R.string.lyrics_pane)
    val open = stringResource(R.string.lyrics_open)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(LineShape)
            .opensWhenPulledUp(onOpen)
            .clickable(null, LinePress, role = Role.Button, onClickLabel = open, onClick = onOpen)
            .clearAndSetSemantics {
                contentDescription = sung?.let { "$name, $it" } ?: name
                role = Role.Button
                onClick(open) { onOpen(); true }
            }
            .heightIn(min = LineHeight)
            .padding(horizontal = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_lyrics), null, Modifier.size(18.dp), tint = colors.textSecondary)
        Crossfade(sung ?: name, Modifier.weight(1f, fill = false), animationSpec = tween(Motion.LYRIC_LIGHT), label = "line") { words ->
            SongText(words, OpenTuneType.PlayerLine, color = colors.textSecondary)
        }
        Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(14.dp), tint = colors.textSecondary)
    }
}

private val LineHeight = 48.dp
private val LineShape = RoundedCornerShape(12.dp)
private val LinePress = PressIndication(LineShape, shrinks = true)
