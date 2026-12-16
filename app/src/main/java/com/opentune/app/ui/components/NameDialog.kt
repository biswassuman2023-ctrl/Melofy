package com.opentune.app.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.opentune.app.domain.model.UserPlaylist
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType

/** Asks for a playlist's name, starting from [initial]. It can only be confirmed with a name that can be saved. */
@Composable
fun NameDialog(
    title: String,
    label: String,
    confirm: String,
    cancel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
) {
    val colors = OpenTuneTheme.colors
    val name = rememberTextFieldState(initial)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (initial.isNotEmpty()) name.edit { selectAll() }
    }
    val valid = UserPlaylist.validName(name.text.toString())
    fun confirmIfValid() {
        val chosen = UserPlaylist.validName(name.text.toString()) ?: return
        onDismiss()
        onConfirm(chosen)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(::confirmIfValid, enabled = valid != null) {
                Text(confirm, style = OpenTuneType.Song, color = if (valid != null) colors.text else colors.textSecondary)
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(cancel, style = OpenTuneType.Song, color = colors.textSecondary) } },
        title = { Text(title, style = OpenTuneType.Section, color = colors.text) },
        text = {
            // Asked for before the dialog's window has the keyboard, the focus is lost on Android 12
            // when the menu that opened the dialog is still closing.
            val windowFocused = LocalWindowInfo.current.isWindowFocused
            LaunchedEffect(windowFocused) { if (windowFocused) focus.requestFocus() }
            OutlinedTextField(
                state = name,
                modifier = Modifier.focusRequester(focus),
                label = { Text(label, style = OpenTuneType.Label) },
                textStyle = OpenTuneType.Body,
                inputTransformation = InputTransformation.maxLength(UserPlaylist.MAX_NAME_LENGTH),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                onKeyboardAction = { confirmIfValid() },
                lineLimits = TextFieldLineLimits.SingleLine,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.text,
                    unfocusedTextColor = colors.text,
                    cursorColor = colors.light,
                    focusedBorderColor = colors.light,
                    unfocusedBorderColor = colors.solidEdge,
                    focusedLabelColor = colors.text,
                    unfocusedLabelColor = colors.textSecondary,
                ),
            )
        },
        shape = RoundedCornerShape(Corner.Dock),
        containerColor = colors.solid,
    )
}
