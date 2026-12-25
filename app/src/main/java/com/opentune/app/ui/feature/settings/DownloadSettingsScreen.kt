package com.opentune.app.ui.feature.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.mascot.CheerWhen

@Composable
fun DownloadSettingsScreen(viewModel: DownloadSettingsViewModel, padding: PaddingValues, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    DownloadSettingsContent(ui, padding, onBack, viewModel::setOnMobile, viewModel::removeAll, modifier)
}

@Composable
fun DownloadSettingsContent(
    ui: DownloadSettingsUi,
    padding: PaddingValues,
    onBack: () -> Unit,
    onMobile: (Boolean) -> Unit,
    onRemoveAll: () -> Unit,
    modifier: Modifier = Modifier,
) = SettingsPage(stringResource(R.string.downloads_title), padding, onBack, modifier) {
    val allowed = ui.onMobile ?: return@SettingsPage
    CheerWhen(ui.songs == 0)
    var asking by rememberSaveable { mutableStateOf(false) }
    val size = Formatter.formatShortFileSize(LocalContext.current, ui.bytes)
    SettingSwitch(
        title = stringResource(R.string.downloads_on_mobile),
        detail = stringResource(if (allowed) R.string.downloads_on_mobile_on else R.string.downloads_on_mobile_off),
        checked = allowed,
        onChange = onMobile,
        divided = false,
    )
    InfoRow(stringResource(R.string.downloads_space), size)
    if (ui.songs > 0) {
        LinkRow(stringResource(R.string.downloads_remove_all), pluralStringResource(R.plurals.library_songs, ui.songs, ui.songs), { asking = true })
    }
    Note(stringResource(R.string.downloads_note))
    if (asking && ui.songs > 0) {
        ConfirmDialog(
            question = stringResource(R.string.downloads_remove_all_question),
            detail = stringResource(R.string.downloads_remove_all_detail),
            confirm = stringResource(R.string.downloads_remove_confirm),
            cancel = stringResource(R.string.dialog_cancel),
            onConfirm = onRemoveAll,
            onDismiss = { asking = false },
        )
    }
}
