package com.opentune.app.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType

/** Asks before something that can't be undone. Solid, never glass. */
@Composable
fun ConfirmDialog(
    question: String,
    detail: String,
    confirm: String,
    cancel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = OpenTuneTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) { Text(confirm, style = OpenTuneType.Song, color = colors.text) }
        },
        dismissButton = { TextButton(onDismiss) { Text(cancel, style = OpenTuneType.Song, color = colors.textSecondary) } },
        title = { Text(question, style = OpenTuneType.Section, color = colors.text) },
        text = { Text(detail, style = OpenTuneType.Body, color = colors.textSecondary) },
        shape = RoundedCornerShape(Corner.Dock),
        containerColor = colors.solid,
    )
}
