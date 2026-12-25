package com.opentune.app.ui.feature.settings

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.ui.components.Choice
import com.opentune.app.ui.components.ChoiceDialog
import com.opentune.app.ui.theme.OpenTuneTheme

@Immutable
class SoundActions(
    val onBack: () -> Unit = {},
    val onWifiQuality: (QualityChoice) -> Unit = {},
    val onMobileQuality: (QualityChoice) -> Unit = {},
    val onOutput: (OutputFormat) -> Unit = {},
    val onSkipSilence: (Boolean) -> Unit = {},
    val onEqualizer: () -> Unit = {},
    /** Where the user's own server is connected. */
    val onServer: () -> Unit = {},
    /** All music sources and what each is used for. */
    val onSources: () -> Unit = {},
)

/** How songs sound, connected to its view model. */
@Composable
fun SoundSettingsScreen(
    viewModel: SoundSettingsViewModel,
    padding: PaddingValues,
    onBack: () -> Unit,
    onServer: () -> Unit,
    onSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // Android asks for the equaliser to be opened for a result: some refuse anything else. Nothing comes back.
    val equalizer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val actions = remember(viewModel, onBack, onServer, onSources, equalizer) {
        SoundActions(
            onBack = onBack,
            onWifiQuality = viewModel::setWifiQuality,
            onMobileQuality = viewModel::setMobileQuality,
            onOutput = viewModel::setOutput,
            onSkipSilence = viewModel::setSkipSilence,
            onEqualizer = {
                try {
                    viewModel.equalizerPanel()?.let(equalizer::launch)
                } catch (_: ActivityNotFoundException) {
                    // It was removed a moment ago; the row goes when the page is next opened.
                }
            },
            onServer = onServer,
            onSources = onSources,
        )
    }
    SoundContent(ui, actions, padding, modifier)
}

/** Only choices that do something: the equaliser isn't there when the phone has none. */
@Composable
fun SoundContent(ui: SoundUiState, actions: SoundActions, padding: PaddingValues, modifier: Modifier = Modifier) =
    SettingsPage(stringResource(R.string.settings_sound), padding, actions.onBack, modifier) {
        val settings = ui.settings ?: return@SettingsPage
        SectionTitle(stringResource(R.string.sound_quality), first = true)
        QualityRow(R.string.sound_on_wifi, settings.wifiQuality, ui, actions, actions.onWifiQuality, divided = false)
        QualityRow(R.string.sound_on_mobile, settings.mobileQuality, ui, actions, actions.onMobileQuality)
        Note(stringResource(R.string.sound_quality_note))
        if (ui.losslessMissing) Note(stringResource(R.string.sound_lossless_missing))

        SectionTitle(stringResource(R.string.sound_sources))
        Note(stringResource(R.string.sound_sources_about))
        LinkRow(
            title = stringResource(if (ui.server == null) R.string.server_connect_one else R.string.server_title),
            detail = ui.server?.address ?: stringResource(R.string.server_connect_one_detail),
            onClick = actions.onServer,
            divided = false,
            chevron = true,
        )
        LinkRow(stringResource(R.string.settings_sources), stringResource(R.string.sound_sources_detail), actions.onSources, chevron = true)

        SectionTitle(stringResource(R.string.sound_output))
        SettingChoice(OutputFormat.entries, settings.output, { stringResource(it.label) }, actions.onOutput)
        Note(stringResource(R.string.sound_output_note))
        val float = settings.output == OutputFormat.FLOAT_32
        SettingSwitch(
            title = stringResource(R.string.sound_skip_silence),
            detail = stringResource(if (float) R.string.sound_skip_silence_float else R.string.sound_skip_silence_detail),
            checked = settings.skipSilence,
            onChange = actions.onSkipSilence,
        )
        if (ui.hasEqualizer) {
            LinkRow(stringResource(R.string.sound_equalizer), stringResource(R.string.sound_equalizer_detail), actions.onEqualizer, chevron = true)
        }
    }

@Composable
private fun QualityRow(
    @StringRes title: Int,
    chosen: QualityChoice,
    ui: SoundUiState,
    actions: SoundActions,
    onChoose: (QualityChoice) -> Unit,
    divided: Boolean = true,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    LinkRow(stringResource(title), stringResource(chosen.label), { choosing = true }, divided)
    if (!choosing) return
    ChoiceDialog(
        title = stringResource(title),
        choices = QualityChoice.entries.map { quality ->
            // Without a source that has it, lossless would be a choice that changes nothing: it leads to what is missing.
            val missing = quality == QualityChoice.LOSSLESS && !ui.losslessExists
            val detail = when {
                !missing -> quality.detail
                ui.server == null -> R.string.quality_lossless_none
                else -> R.string.quality_lossless_unused
            }
            Choice(stringResource(quality.label), stringResource(detail), chosen = quality == chosen) {
                when {
                    !missing -> onChoose(quality)
                    ui.server == null -> actions.onServer()
                    else -> actions.onSources()
                }
            }
        },
        onDismiss = { choosing = false },
    )
}

internal val QualityChoice.label: Int
    @StringRes get() = when (this) {
        QualityChoice.AUTOMATIC -> R.string.quality_automatic
        QualityChoice.LOW -> R.string.quality_low
        QualityChoice.MEDIUM -> R.string.quality_medium
        QualityChoice.HIGH -> R.string.quality_high
        QualityChoice.LOSSLESS -> R.string.quality_lossless
    }

private val QualityChoice.detail: Int
    @StringRes get() = when (this) {
        QualityChoice.AUTOMATIC -> R.string.quality_automatic_detail
        QualityChoice.LOW -> R.string.quality_low_detail
        QualityChoice.MEDIUM -> R.string.quality_medium_detail
        QualityChoice.HIGH -> R.string.quality_high_detail
        QualityChoice.LOSSLESS -> R.string.quality_lossless_detail
    }

private val OutputFormat.label: Int
    @StringRes get() = when (this) {
        OutputFormat.PCM_16 -> R.string.output_16
        OutputFormat.FLOAT_32 -> R.string.output_float
    }

@Preview
@Composable
private fun SoundPreview() = OpenTuneTheme {
    SoundContent(SoundUiState(PlaybackSettings(), hasEqualizer = true), SoundActions(), PaddingValues())
}
