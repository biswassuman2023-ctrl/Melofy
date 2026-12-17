package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.components.FormField
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.components.PasswordField
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

@Composable
fun MusicServerScreen(viewModel: MusicServerViewModel, padding: PaddingValues, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    MusicServerContent(ui, padding, onBack, viewModel::connect, viewModel::disconnect, modifier)
}

/** Signing in to a server, or the one that is connected. */
@Composable
fun MusicServerContent(
    ui: MusicServerUiState,
    padding: PaddingValues,
    onBack: () -> Unit,
    onConnect: (address: String, username: String, password: String) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) = SettingsPage(stringResource(R.string.server_title), padding, onBack, modifier) {
    when {
        !ui.known -> Unit
        ui.server != null -> Connected(ui.server, onDisconnect)
        else -> SignIn(ui, onConnect)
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
    Column(Modifier.padding(top = Space.Small), verticalArrangement = Arrangement.spacedBy(Space.Medium)) {
        FormField(address, stringResource(R.string.server_address), keyboard = KeyboardType.Uri)
        FormField(username, stringResource(R.string.server_username), content = ContentType.Username)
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
private fun Connected(server: MusicServer, onDisconnect: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    InfoRow(stringResource(R.string.server_address), server.address, divided = false)
    InfoRow(stringResource(R.string.server_username), server.username)
    LinkRow(stringResource(R.string.server_disconnect), stringResource(R.string.server_disconnect_detail), { asking = true })
    if (asking) {
        ConfirmDialog(
            question = stringResource(R.string.server_disconnect_question),
            detail = stringResource(R.string.server_disconnect_detail),
            confirm = stringResource(R.string.server_disconnect),
            cancel = stringResource(R.string.dialog_cancel),
            onConfirm = onDisconnect,
            onDismiss = { asking = false },
        )
    }
}

private val ConnectProblem.words: Int
    get() = when (this) {
        ConnectProblem.BAD_ADDRESS -> R.string.server_bad_address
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
    MusicServerContent(MusicServerUiState(known = true, problem = ConnectProblem.WRONG_SIGN_IN), PaddingValues(), {}, { _, _, _ -> }, {})
}
