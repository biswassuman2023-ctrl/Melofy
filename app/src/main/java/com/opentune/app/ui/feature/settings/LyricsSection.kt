package com.opentune.app.ui.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.opentune.app.R
import com.opentune.app.domain.model.LyricsSource
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.mascot.CheerWhen

/** Lyrics in Settings: whether they are shown, who is asked, and how many songs' words are kept. */
@Immutable
data class LyricsSettings(
    val show: Boolean,
    val sources: List<LyricsSource>,
    val savedSongs: Int,
)

@Immutable
class LyricsSettingsActions(
    val onShow: (Boolean) -> Unit = {},
    val onUse: (ProviderId, Boolean) -> Unit = { _, _ -> },
    val onClear: () -> Unit = {},
)

/** The main switch says what leaves the phone; with it off the sources have nothing to say. */
@Composable
internal fun LyricsSection(lyrics: LyricsSettings, actions: LyricsSettingsActions) {
    var askingToClear by rememberSaveable { mutableStateOf(false) }
    SettingSwitch(
        title = stringResource(R.string.settings_show_lyrics),
        detail = stringResource(if (lyrics.show) R.string.settings_show_lyrics_detail else R.string.settings_show_lyrics_off),
        checked = lyrics.show,
        onChange = actions.onShow,
        divided = false,
    )
    if (lyrics.show) {
        lyrics.sources.forEach { source ->
            SettingSwitch(
                title = source.name,
                detail = lyricsStatusText(source.use.status(lyrics.sources.map { it.use })),
                checked = source.use.enabled,
                onChange = { actions.onUse(source.id, it) },
            )
        }
    }
    val saved = lyrics.savedSongs
    CheerWhen(saved == 0)
    if (saved == 0) return
    LinkRow(
        title = stringResource(R.string.settings_clear_lyrics),
        detail = pluralStringResource(R.plurals.library_songs, saved, saved),
        onClick = { askingToClear = true },
    )
    if (askingToClear) {
        ConfirmDialog(
            question = stringResource(R.string.settings_clear_lyrics_question),
            detail = stringResource(R.string.settings_clear_lyrics_detail),
            confirm = stringResource(R.string.clear_queue_confirm),
            cancel = stringResource(R.string.dialog_cancel),
            onConfirm = actions.onClear,
            onDismiss = { askingToClear = false },
        )
    }
}

@Composable
private fun lyricsStatusText(status: UseStatus): String = stringResource(
    when (status) {
        UseStatus.WORKING -> R.string.settings_working
        UseStatus.TROUBLE -> R.string.settings_trouble
        UseStatus.NOT_CHECKED -> R.string.settings_not_checked
        UseStatus.OFF -> R.string.settings_off
        UseStatus.OFF_NOTHING_LEFT -> R.string.settings_lyrics_stop
    },
)
