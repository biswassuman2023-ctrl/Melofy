package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** The typeface's licence, word for word, as it ships with Melofy. */
@Composable
fun LicenceScreen(viewModel: LicenceViewModel, padding: PaddingValues, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val text by viewModel.text.collectAsStateWithLifecycle(initialValue = "")
    LicenceContent(text, padding, onBack, modifier)
}

/** [text] is empty while it is read, null if it couldn't be. */
@Composable
fun LicenceContent(text: String?, padding: PaddingValues, onBack: () -> Unit, modifier: Modifier = Modifier) =
    SettingsPage(stringResource(R.string.settings_licence), padding, onBack, modifier) {
        SelectionContainer(Modifier.padding(vertical = Space.Small)) {
            Text(
                text ?: stringResource(R.string.licence_unreadable),
                style = OpenTuneType.Artist,
                color = if (text == null) OpenTuneTheme.colors.error else OpenTuneTheme.colors.textSecondary,
            )
        }
    }
