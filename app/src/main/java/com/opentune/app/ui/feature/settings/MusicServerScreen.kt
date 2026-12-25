package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.ConnectProblem
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.components.FormField
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.components.PasswordField
import com.opentune.app.ui.mascot.CheerWhen
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

@Composable
fun MusicServerScreen(viewModel: MusicServerViewModel, padding: PaddingValues, onBack: () -> Unit, onSound: () -> Unit, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val actions = remember(viewModel, onBack, onSound) {
        ServerActions(onBack, viewModel::connect, viewModel::disconnect, viewModel::checkAgain, viewModel::playLosslessOnWifi, onSound, viewModel::preferServer)
    }
    MusicServerContent(ui, padding, actions, modifier)
}

@Immutable
class ServerActions(
    val onBack: () -> Unit = {},
    val onConnect: (address: String, username: String, password: String) -> Unit = { _, _, _ -> },
    val onDisconnect: () -> Unit = {},
    val onCheckAgain: () -> Unit = {},
    val onLosslessOnWifi: () -> Unit = {},
    /** The page where quality is chosen. */
    val onSound: () -> Unit = {},
    val onPrefer: (Boolean) -> Unit = {},
)

/** Signing in to a server, or the one that is connected. */
@Composable
fun MusicServerContent(
    ui: MusicServerUiState,
    padding: PaddingValues,
    actions: ServerActions,
    modifier: Modifier = Modifier,
) = SettingsPage(stringResource(R.string.server_title), padding, actions.onBack, modifier) {
    if (ui.known) CheerWhen(ui.server != null)
    when {
        !ui.known -> Unit
        ui.server != null -> Connected(ui.server, ui, actions)
        else -> SignIn(ui, actions.onConnect)
    }
}

@Composable
private fun SignIn(ui: MusicServerUiState, onConnect: (String, String, String) -> Unit) {
    val address = rememberTextFieldState()
    val username = rememberTextFieldState()
    // Never saved with the screen: after the app is closed it is typed again.
    val password = remember { TextFieldState() }
    val keyboard = LocalSoftwareKeyboardController.current
    val connect = {
        keyboard?.hide()
        onConnect(address.text.toString(), username.text.toString(), password.text.toString())
    }
    Note(stringResource(R.string.server_about))
    Note(stringResource(R.string.server_lossless_needs))
    Column(Modifier.padding(top = Space.Small), verticalArrangement = Arrangement.spacedBy(Space.Medium)) {
        FormField(address, stringResource(R.string.server_address), keyboard = KeyboardType.Uri, help = stringResource(R.string.server_address_help))
        FormField(username, stringResource(R.string.server_username), content = ContentType.Username, help = stringResource(R.string.server_username_help))
        PasswordField(password, stringResource(R.string.server_password), onDone = connect)
        ui.problem?.takeIf { !ui.connecting }?.let {
            Text(
                stringResource(it.words),
                style = OpenTuneType.Body,
                color = OpenTuneTheme.colors.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        MainButton(stringResource(if (ui.connecting) R.string.server_connecting else R.string.server_connect), { if (!ui.connecting) connect() })
    }
    Note(stringResource(R.string.server_password_note))
}

@Composable
private fun Connected(server: MusicServer, ui: MusicServerUiState, actions: ServerActions) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Status(ui.check, actions.onCheckAgain)
    InfoRow(stringResource(R.string.server_address), server.address)
    InfoRow(stringResource(R.string.server_username), server.username)
    ui.quality?.let {
        SettingSwitch(
            stringResource(R.string.server_prefer),
            stringResource(if (it.preferOwnServer) R.string.server_prefer_on else R.string.server_prefer_off),
            it.preferOwnServer,
            actions.onPrefer,
            divided = false,
        )
        LosslessStep(it, actions)
    }
    SectionTitle(stringResource(R.string.server_leave))
    LinkRow(stringResource(R.string.server_disconnect), stringResource(R.string.server_disconnect_detail), { asking = true }, divided = false)
    if (asking) {
        ConfirmDialog(
            question = stringResource(R.string.server_disconnect_question),
            detail = stringResource(R.string.server_disconnect_detail),
            confirm = stringResource(R.string.server_disconnect),
            cancel = stringResource(R.string.dialog_cancel),
            onConfirm = actions.onDisconnect,
            onDismiss = { asking = false },
        )
    }
}

/** Connected is only said once the server has answered; pressing asks it again. */
@Composable
private fun Status(check: ServerCheck, onCheckAgain: () -> Unit) {
    val title = when (check) {
        ServerCheck.Asking -> R.string.server_checking
        ServerCheck.Answers -> R.string.server_connected
        is ServerCheck.Fails -> R.string.server_not_answering
    }
    val detail = when (check) {
        ServerCheck.Asking -> null
        ServerCheck.Answers -> stringResource(R.string.server_connected_detail)
        is ServerCheck.Fails -> stringResource(check.problem.words) + " " + stringResource(R.string.server_check_again)
    }
    Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        LinkRow(stringResource(title), detail, onCheckAgain, divided = false)
    }
}

/** A connected server sends MP3 copies of larger files until lossless is chosen, so choosing it is offered here. */
@Composable
private fun LosslessStep(quality: PlaybackSettings, actions: ServerActions) {
    val chosen = quality.wifiQuality == QualityChoice.LOSSLESS
    SectionTitle(stringResource(R.string.quality_lossless))
    Note(stringResource(if (chosen) R.string.server_lossless_on else R.string.server_lossless_off))
    if (!chosen) MainButton(stringResource(R.string.server_lossless_choose), actions.onLosslessOnWifi)
    LinkRow(
        title = stringResource(R.string.server_quality),
        detail = stringResource(R.string.server_quality_now, stringResource(quality.wifiQuality.label), stringResource(quality.mobileQuality.label)),
        onClick = actions.onSound,
        divided = false,
        chevron = true,
    )
}

private val ConnectProblem.words: Int
    get() = when (this) {
        ConnectProblem.BAD_ADDRESS -> R.string.server_bad_address
        ConnectProblem.NO_SIGN_IN -> R.string.server_no_sign_in
        ConnectProblem.NOT_TRUSTED -> R.string.server_not_trusted
        ConnectProblem.NOT_SECURE -> R.string.server_not_secure
        ConnectProblem.UNREACHABLE -> R.string.server_unreachable
        ConnectProblem.NOT_A_MUSIC_SERVER -> R.string.server_not_one
        ConnectProblem.WRONG_SIGN_IN -> R.string.server_wrong_sign_in
        ConnectProblem.OTHER_SIGN_IN -> R.string.server_other_sign_in
        ConnectProblem.NOT_SAVED -> R.string.server_not_saved
    }

@Preview
@Composable
private fun SignInPreview() = OpenTuneTheme {
    MusicServerContent(MusicServerUiState(known = true, problem = ConnectProblem.WRONG_SIGN_IN), PaddingValues(), ServerActions())
}

@Preview
@Composable
private fun ConnectedPreview() = OpenTuneTheme {
    val ui = MusicServerUiState(true, MusicServer("https://music.example.com", "sam"), check = ServerCheck.Answers, quality = PlaybackSettings())
    MusicServerContent(ui, PaddingValues(), ServerActions())
}
