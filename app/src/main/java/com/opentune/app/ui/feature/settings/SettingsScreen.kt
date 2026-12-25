package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.AppIcon
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.MusicSource
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SettingsColour
import com.opentune.app.domain.model.SourceUse
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.ui.feature.account.AccountViewModel
import com.opentune.app.ui.theme.DeviceEffects
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.rememberDeviceEffects

/** What Settings can be asked to do. */
@Immutable
class SettingsActions(
    val onBack: () -> Unit,
    val onTheme: (ThemeChoice) -> Unit,
    val onSolidPanels: (Boolean) -> Unit,
    val onLessMotion: (Boolean) -> Unit,
    val onUseForSearch: (ProviderId, Boolean) -> Unit,
    val onUseForPlaying: (ProviderId, Boolean) -> Unit,
    val onClearRecent: () -> Unit,
    val onLicence: () -> Unit,
    val onRememberPlays: (Boolean) -> Unit = {},
    val onClearPlayed: () -> Unit = {},
    val lyrics: LyricsSettingsActions = LyricsSettingsActions(),
    val onServer: () -> Unit = {},
    val onAppIcon: (AppIcon) -> Unit = {},
    val onColour: (SettingsColour) -> Unit = {},
)

/** Settings' first page: what there is to set, each part on a page of its own. */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    padding: PaddingValues,
    onBack: (() -> Unit)?,
    onOpen: (SettingsSection) -> Unit,
    account: AccountViewModel,
    modifier: Modifier = Modifier,
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val who by account.ui.collectAsStateWithLifecycle()
    SettingsMenu(ui, padding, onBack, onOpen, modifier, who)
}

/** One part of Settings, connected to its view model. The account, Sound, Your library and Downloads have their own. */
@Composable
fun SettingsSectionScreen(
    section: SettingsSection,
    viewModel: SettingsViewModel,
    padding: PaddingValues,
    onBack: () -> Unit,
    onLicence: () -> Unit,
    onServer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val actions = remember(viewModel, onBack, onLicence, onServer) {
        SettingsActions(
            onBack = onBack,
            onTheme = viewModel::setTheme,
            onSolidPanels = viewModel::setSolidPanels,
            onLessMotion = viewModel::setLessMotion,
            onUseForSearch = viewModel::setUsedForSearch,
            onUseForPlaying = viewModel::setUsedForPlaying,
            onClearRecent = viewModel::clearRecentSearches,
            onLicence = onLicence,
            onRememberPlays = viewModel::setRememberPlays,
            onClearPlayed = viewModel::clearRecentlyPlayed,
            lyrics = LyricsSettingsActions(viewModel::setShowLyrics, viewModel::setLyricsSource, viewModel::clearLyrics),
            onServer = onServer,
            onAppIcon = viewModel::setAppIcon,
            onColour = viewModel::setSettingsColour,
        )
    }
    SettingsSectionContent(section, ui, actions, padding, rememberDeviceEffects(), appVersion(LocalContext.current), modifier)
}

/** What hasn't been read yet isn't shown. */
@Composable
fun SettingsSectionContent(
    section: SettingsSection,
    ui: SettingsUiState,
    actions: SettingsActions,
    padding: PaddingValues,
    device: DeviceEffects,
    version: String?,
    modifier: Modifier = Modifier,
) = SettingsPage(stringResource(section.title), padding, actions.onBack, modifier) {
    when (section) {
        SettingsSection.ACCOUNT, SettingsSection.SOUND, SettingsSection.LIBRARY, SettingsSection.DOWNLOADS -> Unit
        SettingsSection.APPEARANCE -> ui.appearance?.let { AppearanceSection(it, ui.appIcon, device, actions) }
        SettingsSection.SOURCES -> if (ui.appearance != null) SourcesSection(ui.sources, ui.server, actions)
        SettingsSection.LYRICS -> ui.lyrics?.let { LyricsSection(it, actions.lyrics) }
        SettingsSection.HISTORY -> HistorySection(ui, actions)
        SettingsSection.ABOUT -> AboutSection(version, actions.onLicence)
    }
}

@Preview
@Composable
private fun SettingsPreview() = OpenTuneTheme {
    SettingsMenu(
        SettingsUiState(
            Appearance(),
            listOf(MusicSource(ProviderId("youtube"), "YouTube Music", SourceUse(true, ProviderHealth.Available), SourceUse(true, ProviderHealth.Unknown))),
            recentSearches = 3,
        ),
        PaddingValues(top = 24.dp),
        onBack = {},
        onOpen = {},
    )
}

@Preview
@Composable
private fun AppearancePreview() = OpenTuneTheme {
    SettingsSectionContent(
        SettingsSection.APPEARANCE,
        SettingsUiState(Appearance()),
        SettingsActions({}, {}, {}, {}, { _, _ -> }, { _, _ -> }, {}, {}),
        PaddingValues(top = 24.dp),
        DeviceEffects(),
        "1.0",
    )
}
