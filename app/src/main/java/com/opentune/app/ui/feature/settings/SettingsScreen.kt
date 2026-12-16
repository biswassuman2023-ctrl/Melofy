package com.opentune.app.ui.feature.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.MusicSource
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SourceUse
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.feature.library.ClearHistoryDialog
import com.opentune.app.ui.theme.DeviceEffects
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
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
)

/** Settings, connected to its view model. */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    padding: PaddingValues,
    onBack: () -> Unit,
    onLicence: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val actions = remember(viewModel, onBack, onLicence) {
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
        )
    }
    SettingsContent(ui, actions, padding, rememberDeviceEffects(), appVersion(LocalContext.current), modifier)
}

/**
 * Plain, with no glass anywhere: the look, each music source's two switches, lyrics, history, and
 * what Melofy is. [device] says what the phone itself asks for, so a switch the phone overrules can
 * say so; [version] is null when Android won't tell.
 */
@Composable
fun SettingsContent(
    ui: SettingsUiState,
    actions: SettingsActions,
    padding: PaddingValues,
    device: DeviceEffects,
    version: String?,
    modifier: Modifier = Modifier,
) {
    val colors = OpenTuneTheme.colors
    val direction = LocalLayoutDirection.current
    var askingToClearPlayed by rememberSaveable { mutableStateOf(false) }
    var askingToClear by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(colors.field, colors.fieldDeep)))
            .verticalScroll(rememberScrollState())
            .padding(
                start = padding.calculateStartPadding(direction),
                end = padding.calculateEndPadding(direction),
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding(),
            ),
    ) {
        PageHead(stringResource(R.string.settings_title), actions.onBack)
        Column(Modifier.padding(horizontal = Space.ScreenEdge).widthIn(max = Widest)) {
            ui.appearance?.let { LookSection(it, device, actions) }
            ui.sources.forEach { SourceSection(it, ui.sources, actions) }
            ui.lyrics?.takeIf { it.sources.isNotEmpty() }?.let { LyricsSection(it, actions.lyrics) }
            if (ui.recentSearches != null) {
                HistorySection(ui, actions, onClearSearches = { askingToClear = true }, onClearPlayed = { askingToClearPlayed = true })
            }
            AboutSection(version, actions.onLicence)
        }
    }
    val recent = ui.recentSearches ?: 0
    val played = ui.recentlyPlayed ?: 0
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

/** Back, then the page's name, which is its heading. */
@Composable
internal fun PageHead(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.padding(start = Space.Small, top = Space.Small, end = Space.ScreenEdge),
        horizontalArrangement = Arrangement.spacedBy(Space.XSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(R.drawable.ic_back, stringResource(R.string.settings_back), onBack, tint = OpenTuneTheme.colors.text)
        Text(title, style = OpenTuneType.Title, color = OpenTuneTheme.colors.text, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun LookSection(appearance: Appearance, device: DeviceEffects, actions: SettingsActions) {
    SectionTitle(stringResource(R.string.settings_look), first = true)
    ThemeChoices(appearance.theme, actions.onTheme, Modifier.padding(bottom = Space.Small))
    val phoneWantsSolid = device.blurOff || device.batterySaver || device.lowMemory
    SwitchRow(
        title = stringResource(R.string.settings_solid_panels),
        detail = stringResource(if (!appearance.solidPanels && phoneWantsSolid) R.string.settings_phone_asks else R.string.settings_solid_panels_detail),
        checked = appearance.solidPanels,
        onChange = actions.onSolidPanels,
        divided = false,
    )
    SwitchRow(
        title = stringResource(R.string.settings_less_motion),
        detail = stringResource(if (!appearance.lessMotion && device.animationsOff) R.string.settings_phone_asks else R.string.settings_less_motion_detail),
        checked = appearance.lessMotion,
        onChange = actions.onLessMotion,
    )
}

/** A source's two switches, kept apart because Melofy stores search and playing apart. */
@Composable
private fun SourceSection(source: MusicSource, all: List<MusicSource>, actions: SettingsActions) {
    SectionTitle(source.name)
    var divided = false
    source.search?.let { use ->
        SwitchRow(
            title = stringResource(R.string.settings_use_for_search),
            detail = statusText(use.status(all.mapNotNull { it.search }), search = true),
            checked = use.enabled,
            onChange = { actions.onUseForSearch(source.id, it) },
            divided = divided,
        )
        divided = true
    }
    source.playing?.let { use ->
        SwitchRow(
            title = stringResource(R.string.settings_use_for_playing),
            detail = statusText(use.status(all.mapNotNull { it.playing }), search = false),
            checked = use.enabled,
            onChange = { actions.onUseForPlaying(source.id, it) },
            divided = divided,
        )
    }
}

@Composable
private fun statusText(status: UseStatus, search: Boolean): String = stringResource(
    when (status) {
        UseStatus.WORKING -> R.string.settings_working
        UseStatus.TROUBLE -> R.string.settings_trouble
        UseStatus.NOT_CHECKED -> R.string.settings_not_checked
        UseStatus.OFF -> R.string.settings_off
        UseStatus.OFF_NOTHING_LEFT -> if (search) R.string.settings_search_stops else R.string.settings_playing_stops
    },
)

/** Clearing asks first; with nothing to clear there is only a sentence, not a button. */
@Composable
private fun HistorySection(ui: SettingsUiState, actions: SettingsActions, onClearSearches: () -> Unit, onClearPlayed: () -> Unit) {
    val recent = ui.recentSearches ?: 0
    SectionTitle(stringResource(R.string.settings_history))
    ui.rememberPlays?.let { on ->
        SwitchRow(
            title = stringResource(R.string.settings_remember_plays),
            detail = stringResource(if (on) R.string.settings_remember_plays_detail else R.string.settings_remember_plays_off),
            checked = on,
            onChange = actions.onRememberPlays,
            divided = false,
        )
    }
    ui.recentlyPlayed?.let { played ->
        if (played > 0) {
            LinkRow(stringResource(R.string.history_clear), pluralStringResource(R.plurals.library_songs, played, played), onClearPlayed)
        } else {
            InfoRow(stringResource(R.string.settings_no_plays), value = null)
        }
    }
    if (recent > 0) {
        LinkRow(
            title = stringResource(R.string.search_clear_recent),
            detail = pluralStringResource(R.plurals.settings_recent_count, recent, recent),
            onClick = onClearSearches,
            divided = ui.rememberPlays != null,
        )
    } else {
        InfoRow(stringResource(R.string.settings_no_recent), value = null, divided = ui.rememberPlays != null)
    }
}

@Composable
private fun AboutSection(version: String?, onLicence: () -> Unit) {
    SectionTitle(stringResource(R.string.settings_about))
    version?.let { InfoRow(stringResource(R.string.settings_version), it, divided = false) }
    LinkRow(
        title = stringResource(R.string.settings_licence),
        detail = stringResource(R.string.settings_licence_detail),
        onClick = onLicence,
        divided = version != null,
        chevron = true,
    )
}

@Composable
internal fun SectionTitle(text: String, first: Boolean = false) {
    Text(
        text,
        style = OpenTuneType.Section,
        color = OpenTuneTheme.colors.text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (first) Space.Large else SectionGap, bottom = Space.Small)
            .semantics { heading() },
    )
}

/** Android's own name for this build, such as 1.0; null if it won't say. */
private fun appVersion(context: Context): String? = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
} catch (_: Exception) {
    null
}

private val SectionGap = 26.dp
private val Widest: Dp = 640.dp

@Preview
@Composable
private fun SettingsPreview() = OpenTuneTheme {
    SettingsContent(
        SettingsUiState(
            Appearance(),
            listOf(MusicSource(ProviderId("youtube"), "YouTube Music", SourceUse(true, ProviderHealth.Available), SourceUse(true, ProviderHealth.Unknown))),
            3,
        ),
        SettingsActions({}, {}, {}, {}, { _, _ -> }, { _, _ -> }, {}, {}),
        PaddingValues(top = 24.dp),
        DeviceEffects(),
        "1.0",
    )
}
