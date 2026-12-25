package com.opentune.app.ui.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.opentune.app.R
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.mascot.CheerWhen
import com.opentune.app.ui.feature.library.ClearHistoryDialog

/** What Melofy remembers. Clearing asks first; with nothing to clear there is only a sentence, not a button. */
@Composable
internal fun HistorySection(ui: SettingsUiState, actions: SettingsActions) {
    var askingToClearPlayed by rememberSaveable { mutableStateOf(false) }
    var askingToClear by rememberSaveable { mutableStateOf(false) }
    val recent = ui.recentSearches ?: return
    val played = ui.recentlyPlayed ?: 0
    CheerWhen(recent == 0)
    CheerWhen(played == 0)
    ui.rememberPlays?.let { on ->
        SettingSwitch(
            title = stringResource(R.string.settings_remember_plays),
            detail = stringResource(if (on) R.string.settings_remember_plays_detail else R.string.settings_remember_plays_off),
            checked = on,
            onChange = actions.onRememberPlays,
            divided = false,
        )
    }
    if (ui.recentlyPlayed != null) {
        if (played > 0) {
            LinkRow(stringResource(R.string.history_clear), pluralStringResource(R.plurals.library_songs, played, played), { askingToClearPlayed = true })
        } else {
            InfoRow(stringResource(R.string.settings_no_plays), value = null)
        }
    }
    if (recent > 0) {
        LinkRow(
            title = stringResource(R.string.search_clear_recent),
            detail = pluralStringResource(R.plurals.settings_recent_count, recent, recent),
            onClick = { askingToClear = true },
            divided = ui.rememberPlays != null,
        )
    } else {
        InfoRow(stringResource(R.string.settings_no_recent), value = null, divided = ui.rememberPlays != null)
    }
    if (askingToClearPlayed && played > 0) ClearHistoryDialog(played, actions.onClearPlayed) { askingToClearPlayed = false }
    if (askingToClear && recent > 0) {
        ConfirmDialog(
            question = stringResource(R.string.search_clear_recent_question),
            detail = pluralStringResource(R.plurals.search_clear_recent_detail, recent, recent),
            confirm = stringResource(R.string.search_clear_recent_confirm),
            cancel = stringResource(R.string.search_cancel),
            onConfirm = actions.onClearRecent,
            onDismiss = { askingToClear = false },
        )
    }
}
