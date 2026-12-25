package com.opentune.app.ui.feature.nowplaying

import com.opentune.app.ui.components.ActionPlace
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.playback.sound.PlayingFormat
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.components.SongAction
import com.opentune.app.ui.components.SongMenu
import com.opentune.app.ui.components.describe
import com.opentune.app.ui.components.menuActions
import com.opentune.app.ui.components.songLength
import com.opentune.app.ui.feature.player.PlayerSong
import com.opentune.app.ui.feature.player.details
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/**
 * The player's More: the lyrics, keeping the song, the sleep timer, search for the artist (not offered when the artist is unknown), the song's
 * details, and clearing the queue, which asks first. Each choice closes the menu.
 */
@Composable
internal fun PlayerMore(song: PlayerSong, anchor: Rect?, actions: NowPlayingActions, onDismiss: () -> Unit, onLyrics: (() -> Unit)? = null) {
    var shown by remember { mutableStateOf(Shown.MENU) }
    // The menu closes itself before it runs the chosen item, so closing only takes effect if no
    // item opened a dialog in the same moment.
    LaunchedEffect(shown) { if (shown == Shown.CLOSED) onDismiss() }
    when (shown) {
        Shown.MENU -> SongMenu(
            title = song.title,
            actions = listOfNotNull(onLyrics?.let { SongAction(R.drawable.ic_lyrics, stringResource(R.string.lyrics_pane), onClick = it) }) +
                actions.saving?.menuActions(song.details()).orEmpty() +
                listOfNotNull(
                    actions.sound?.let { SongAction(R.drawable.ic_timer, sleepTimerLabel(it.sleepTimer)) { shown = Shown.SLEEP } },
                ) +
                playerActions(song, actions.onSearchArtist, onDetails = { shown = Shown.DETAILS }, onClear = { shown = Shown.CLEAR }),
            onDismiss = { if (shown == Shown.MENU) shown = Shown.CLOSED },
            anchor = anchor,
        )
        Shown.DETAILS -> SongDetails(song, actions.sound?.format?.collectAsStateWithLifecycle()?.value, reads = actions.sound != null, onDismiss)
        Shown.SLEEP -> actions.sound?.let { SleepTimerDialog(it.sleepTimer, onDismiss) }
        Shown.CLEAR -> ConfirmDialog(
            question = stringResource(R.string.clear_queue_question),
            detail = stringResource(R.string.clear_queue_detail),
            confirm = stringResource(R.string.clear_queue_confirm),
            cancel = stringResource(R.string.dialog_cancel),
            onConfirm = actions.onClearQueue,
            onDismiss = onDismiss,
        )
        Shown.CLOSED -> Unit
    }
}

private enum class Shown { MENU, DETAILS, SLEEP, CLEAR, CLOSED }

@Composable
private fun playerActions(
    song: PlayerSong,
    onSearchArtist: (String) -> Unit,
    onDetails: () -> Unit,
    onClear: () -> Unit,
): List<SongAction> = listOfNotNull(
    song.artist?.takeIf { it.isNotBlank() }?.let { artist ->
        SongAction(R.drawable.ic_search, stringResource(R.string.player_search_artist, artist)) { onSearchArtist(artist) }
    },
    SongAction(R.drawable.ic_info, stringResource(R.string.player_song_details), onClick = onDetails),
    SongAction(R.drawable.ic_clear_queue, stringResource(R.string.player_clear_queue), ActionPlace.REMOVE, onClick = onClear),
)

/**
 * Title, artist, album and length, whatever is known of them; then the sound: what is really heard,
 * read from the file, or that it isn't known yet; the quality it was asked for in; and what the
 * source says of its own file. Solid, like every dialog.
 */
@Composable
private fun SongDetails(song: PlayerSong, format: PlayingFormat?, reads: Boolean, onDismiss: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val facts = listOfNotNull(
        R.string.details_title to song.title,
        song.artist?.let { R.string.details_artist to it },
        song.album?.let { R.string.details_album to it },
        song.duration.songLength()?.let { R.string.details_length to it },
    ) + if (reads) soundFacts(format?.takeIf { it.songId == song.id }) else emptyList()
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.dialog_close), style = OpenTuneType.Song, color = colors.text) } },
        title = { Text(stringResource(R.string.player_song_details), style = OpenTuneType.Section, color = colors.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.Medium)) {
                facts.forEach { (label, value) ->
                    Column {
                        Text(stringResource(label), style = OpenTuneType.Label, color = colors.textSecondary, modifier = Modifier.semantics { heading() })
                        SongText(value, OpenTuneType.Body, color = colors.text, maxLines = 5)
                    }
                }
            }
        },
        shape = RoundedCornerShape(Corner.Dock),
        containerColor = colors.solid,
    )
}

/** Never a guess: what the sound is comes from the player alone, and what the source says is called that. */
@Composable
private fun soundFacts(format: PlayingFormat?): List<Pair<Int, String>> {
    val resources = LocalResources.current
    val origin = format?.origin
    val source = origin?.source
    val copied = when {
        source == null || source.isSentAsItIs -> null
        origin.quality == AudioQuality.LOSSLESS -> R.string.details_copy_unplayable
        else -> R.string.details_copy_quality
    }
    val asked = when {
        origin == null -> null
        origin.isOnPhone -> R.string.details_on_phone
        else -> origin.quality?.label
    }
    return listOfNotNull(
        R.string.details_format to (format?.describe(resources) ?: stringResource(R.string.details_format_unknown)),
        origin?.from?.let { R.string.details_from to it },
        asked?.let { R.string.details_quality to stringResource(it) },
        source?.describe(resources)?.let { R.string.details_source to it },
        copied?.let { R.string.details_copy to stringResource(it) },
    )
}

private val AudioQuality.label: Int
    get() = when (this) {
        AudioQuality.LOW -> R.string.quality_low
        AudioQuality.NORMAL -> R.string.quality_medium
        AudioQuality.HIGH -> R.string.quality_high
        AudioQuality.LOSSLESS -> R.string.quality_lossless
    }
