package com.opentune.app.ui.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.UserPlaylist
import com.opentune.app.ui.components.NameDialog
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.SquareMosaic
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** Which playlist a song should go in: a new one, or one of those there are. Solid, like every dialog. */
@Composable
fun PlaylistPicker(
    playlists: Loaded<List<UserPlaylist>>,
    onChoose: (UserPlaylist) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = OpenTuneTheme.colors
    var naming by rememberSaveable { mutableStateOf(false) }
    if (naming) {
        NewPlaylistDialog(onCreate = onCreate, onDismiss = onDismiss)
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.dialog_cancel), style = OpenTuneType.Song, color = colors.textSecondary) } },
        title = { Text(stringResource(R.string.song_menu_add_to_playlist), style = OpenTuneType.Section, color = colors.text) },
        text = {
            LazyColumn {
                item(key = "new") {
                    Choice(stringResource(R.string.playlist_new), detail = null, onClick = { naming = true }) {
                        Box(Modifier.size(Picture), Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_add), null, Modifier.size(ControlSize.Icon), tint = colors.text)
                        }
                    }
                }
                when (playlists) {
                    Loaded.Loading -> Unit
                    Loaded.Failed -> item(key = "failed") {
                        Text(stringResource(R.string.library_failed_title), style = OpenTuneType.Body, color = colors.error)
                    }
                    is Loaded.Ready -> items(playlists.value, key = { it.id.value }) { playlist ->
                        Choice(
                            name = playlist.name,
                            detail = pluralStringResource(R.plurals.library_songs, playlist.songCount, playlist.songCount),
                            onClick = {
                                onDismiss()
                                onChoose(playlist)
                            },
                        ) { SquareMosaic(playlist.covers, Modifier.size(Picture)) }
                    }
                }
            }
        },
        shape = RoundedCornerShape(Corner.Dock),
        containerColor = colors.solid,
    )
}

@Composable
internal fun NewPlaylistDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) = NameDialog(
    title = stringResource(R.string.playlist_new),
    label = stringResource(R.string.playlist_name),
    confirm = stringResource(R.string.playlist_create),
    cancel = stringResource(R.string.dialog_cancel),
    onConfirm = onCreate,
    onDismiss = onDismiss,
)

@Composable
private fun Choice(name: String, detail: String?, onClick: () -> Unit, picture: @Composable () -> Unit) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ControlSize.Row)
            .clip(ChoiceShape)
            .clickable(interactionSource = null, indication = ChoicePress, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .clip(PictureShape)
                .background(colors.hairline)
                .border(1.dp, colors.hairline, PictureShape),
        ) { picture() }
        Column(Modifier.weight(1f).padding(vertical = Space.Small)) {
            SongText(name, OpenTuneType.Song, color = colors.text)
            detail?.let { Text(it, style = OpenTuneType.Artist, color = colors.textSecondary) }
        }
    }
}

private val Picture = 52.dp
private val PictureShape = RoundedCornerShape(Corner.Thumb)
private val ChoiceShape = RoundedCornerShape(14.dp)
private val ChoicePress = PressIndication(ChoiceShape)
