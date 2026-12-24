package com.opentune.app.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType

/** One line to type in on a page, exactly as it is typed: nothing is corrected or capitalised. */
@Composable
fun FormField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    content: ContentType? = null,
    /** What belongs in it, under the field. */
    help: String? = null,
) = OutlinedTextField(
    state = state,
    modifier = modifier.fillMaxWidth().semantics { content?.let { contentType = it } },
    label = { Text(label, style = OpenTuneType.Label) },
    supportingText = help?.let { { Text(it, style = OpenTuneType.Label, color = OpenTuneTheme.colors.textSecondary) } },
    textStyle = OpenTuneType.Body,
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboard, ImeAction.Next),
    lineLimits = TextFieldLineLimits.SingleLine,
    colors = formFieldColors(),
)

/** A password: only its last letter is seen, for a moment. [onDone] is the keyboard's own button. */
@Composable
fun PasswordField(state: TextFieldState, label: String, onDone: () -> Unit, modifier: Modifier = Modifier) = OutlinedSecureTextField(
    state = state,
    modifier = modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
    label = { Text(label, style = OpenTuneType.Label) },
    textStyle = OpenTuneType.Body,
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Password, ImeAction.Done),
    onKeyboardAction = { onDone() },
    colors = formFieldColors(),
)

@Composable
internal fun formFieldColors(): TextFieldColors {
    val colors = OpenTuneTheme.colors
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.text,
        unfocusedTextColor = colors.text,
        cursorColor = colors.light,
        focusedBorderColor = colors.light,
        unfocusedBorderColor = colors.solidEdge,
        focusedLabelColor = colors.text,
        unfocusedLabelColor = colors.textSecondary,
    )
}
